package de.oberamsystems.slm.service.job;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.Job;
import de.oberamsystems.slm.model.JobRepository;
import de.oberamsystems.slm.model.JobStatus;
import de.oberamsystems.slm.service.LearningPlanGeneratorService;
import de.oberamsystems.slm.service.job.JobHandler.JobOutcome;
import jakarta.annotation.PreDestroy;

/**
 * Unified FIFO executor, lifecycle manager, and startup recovery engine for all
 * polymorphic {@link Job} subclasses (ADR 055).
 */
@Service
public class JobExecutionService {

	private static final Logger log = LoggerFactory.getLogger(JobExecutionService.class);
	public static final List<JobStatus> ACTIVE_STATUSES = List.of(JobStatus.QUEUED, JobStatus.RUNNING);

	public record EnqueuedJob<T extends Job>(T job, int queuePosition) {
	}

	public record BackgroundJobView(
			UUID id,
			String jobType,
			String queueName,
			@Nullable String title,
			JobStatus status,
			@Nullable Integer queuePosition,
			@Nullable Integer progressPercent,
			long elapsedSeconds,
			@Nullable String message,
			@Nullable String resultUrl,
			OffsetDateTime createdAt,
			@Nullable OffsetDateTime startedAt,
			@Nullable OffsetDateTime finishedAt) {
	}

	public record BackgroundQueueSnapshot(
			int activeCount,
			int runningCount,
			int queuedCount,
			int llmConcurrency,
			List<BackgroundJobView> jobs) {
	}

	private record ClaimedJob(UUID id, String jobType, String queueName) {
	}

	private final JobRepository jobRepo;
	private final @Nullable PlatformTransactionManager transactionManager;
	private final Map<String, JobHandler<?>> handlersByType = new ConcurrentHashMap<>();
	private final Map<String, ExecutorService> executorsByQueue = new ConcurrentHashMap<>();
	private final int llmConcurrency;
	private final int defaultConcurrency;

	@Autowired
	public JobExecutionService(
			JobRepository jobRepo,
			List<JobHandler<?>> handlers,
			PlatformTransactionManager transactionManager,
			@Value("${slm.jobs.llm-concurrency:1}") int llmConcurrency,
			@Value("${slm.jobs.default-concurrency:2}") int defaultConcurrency) {
		this(jobRepo, handlers, (PlatformTransactionManager) transactionManager, llmConcurrency, defaultConcurrency, null);
	}

	public JobExecutionService(
			JobRepository jobRepo,
			List<JobHandler<?>> handlers,
			@Nullable PlatformTransactionManager transactionManager,
			int llmConcurrency,
			int defaultConcurrency,
			@Nullable Map<String, ExecutorService> customExecutors) {
		this.jobRepo = jobRepo;
		this.transactionManager = transactionManager;
		this.llmConcurrency = Math.max(1, llmConcurrency);
		this.defaultConcurrency = Math.max(1, defaultConcurrency);
		for (JobHandler<?> h : handlers) {
			this.handlersByType.put(h.getJobType(), h);
		}
		if (customExecutors != null) {
			this.executorsByQueue.putAll(customExecutors);
		} else {
			this.executorsByQueue.put(Job.QUEUE_LLM, createFifoExecutor("slm-job-llm-", this.llmConcurrency));
			this.executorsByQueue.put(Job.QUEUE_DEFAULT, createFifoExecutor("slm-job-default-", this.defaultConcurrency));
		}
	}

	private static ExecutorService createFifoExecutor(String prefix, int concurrency) {
		AtomicInteger threadNum = new AtomicInteger(1);
		ThreadFactory factory = runnable -> {
			Thread t = new Thread(runnable, prefix + threadNum.getAndIncrement());
			t.setDaemon(true);
			return t;
		};
		return new ThreadPoolExecutor(
				concurrency,
				concurrency,
				0L,
				TimeUnit.MILLISECONDS,
				new LinkedBlockingQueue<>(),
				factory);
	}

	public int getLlmConcurrency() {
		return llmConcurrency;
	}

	@EventListener(ApplicationReadyEvent.class)
	public void recoverJobsOnStartup() {
		List<ClaimedJob> toRequeue = inTransaction(() -> {
			List<Job> active = jobRepo.findByStatusInOrderByCreatedAtAsc(ACTIVE_STATUSES);
			List<ClaimedJob> queued = new ArrayList<>();
			OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId());
			for (Job job : active) {
				UUID id = job.getId();
				if (id == null) {
					continue;
				}
				if (job.getStatus() == JobStatus.RUNNING) {
					job.setStatus(JobStatus.FAILED);
					job.setFinishedAt(now);
					job.setMessage("Interrupted by application restart.");
					jobRepo.save(job);
					JobHandler<?> handler = handlersByType.get(job.getJobType());
					if (handler != null) {
						try {
							handler.onFailed(id, "Interrupted by application restart.");
						} catch (Exception ex) {
							log.warn("Job onFailed hook error during startup recovery for {}: {}", id, ex.getMessage());
						}
					}
				} else if (job.getStatus() == JobStatus.QUEUED) {
					queued.add(new ClaimedJob(id, job.getJobType(), job.getQueueName()));
				}
			}
			return queued;
		});
		if (!toRequeue.isEmpty()) {
			log.info("Re-queuing {} pending background job(s) after startup.", toRequeue.size());
			for (ClaimedJob cj : toRequeue) {
				submitToQueue(cj.id(), cj.queueName());
			}
		}
	}

	@PreDestroy
	public void shutdown() {
		for (ExecutorService ex : executorsByQueue.values()) {
			ex.shutdownNow();
		}
	}

	public <T extends Job> EnqueuedJob<T> enqueue(T job) {
		EnqueuedJob<T> result = inTransaction(() -> {
			job.setStatus(JobStatus.QUEUED);
			if (job.getCreatedAt() == null) {
				job.setCreatedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
			}
			T saved = jobRepo.saveAndFlush(job);
			List<Job> queueActive = jobRepo.findByQueueNameAndStatusInOrderByCreatedAtAsc(
					saved.getQueueName(), ACTIVE_STATUSES);
			int pos = computeQueuePosition(queueActive, saved.getId());
			return new EnqueuedJob<>(saved, pos);
		});
		UUID jobId = result.job().getId();
		if (jobId != null) {
			scheduleDispatchAfterCommit(jobId, result.job().getQueueName());
		}
		return result;
	}

	public void dispatchExisting(UUID jobId, String queueName) {
		scheduleDispatchAfterCommit(jobId, queueName);
	}

	public Job cancelJob(UUID jobId) {
		return inTransaction(() -> {
			Job job = jobRepo.findById(jobId)
					.orElseThrow(() -> new IllegalArgumentException("Background job not found: " + jobId));
			if (job.getStatus() == JobStatus.RUNNING) {
				throw new IllegalStateException("Job is already running and cannot be cancelled.");
			}
			if (job.getStatus() != JobStatus.QUEUED) {
				throw new IllegalStateException("Job has already finished (" + job.getStatus() + ").");
			}
			job.setStatus(JobStatus.CANCELLED);
			job.setFinishedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
			job.setMessage("Cancelled while waiting in queue.");
			Job saved = jobRepo.save(job);
			JobHandler<?> handler = handlersByType.get(saved.getJobType());
			if (handler != null) {
				try {
					handler.onFailed(jobId, "Cancelled while waiting in queue.");
				} catch (Exception ex) {
					log.warn("Job onFailed hook error during cancel for {}: {}", jobId, ex.getMessage());
				}
			}
			return saved;
		});
	}

	public void updateProgress(UUID jobId, int progressPercent, @Nullable String message) {
		inTransactionVoid(() -> jobRepo.findById(jobId).ifPresent(j -> {
			if (j.getStatus() == JobStatus.RUNNING) {
				j.setProgressPercent(progressPercent);
				if (message != null && !message.isBlank()) {
					j.setMessage(message);
				}
				jobRepo.save(j);
			}
		}));
	}

	public BackgroundQueueSnapshot getQueueSnapshot(@Nullable String jobType, @Nullable String queueName) {
		return inTransaction(() -> {
			List<Job> activeAll = (queueName != null && !queueName.isBlank())
					? jobRepo.findByQueueNameAndStatusInOrderByCreatedAtAsc(queueName.trim(), ACTIVE_STATUSES)
					: jobRepo.findByStatusInOrderByCreatedAtAsc(ACTIVE_STATUSES);

			Map<String, Integer> queuedCounterByQueue = new HashMap<>();
			Map<UUID, Integer> queuePosById = new HashMap<>();
			int runningCount = 0;
			int queuedCount = 0;
			for (Job j : activeAll) {
				if (j.getStatus() == JobStatus.RUNNING) {
					runningCount++;
				} else if (j.getStatus() == JobStatus.QUEUED && j.getId() != null) {
					queuedCount++;
					int pos = queuedCounterByQueue.merge(j.getQueueName(), 1, Integer::sum);
					queuePosById.put(j.getId(), pos);
				}
			}

			List<Job> recent;
			if (jobType != null && !jobType.isBlank()) {
				recent = jobRepo.findTop30ByJobTypeOrderByCreatedAtDesc(jobType.trim());
			} else if (queueName != null && !queueName.isBlank()) {
				recent = jobRepo.findTop30ByQueueNameOrderByCreatedAtDesc(queueName.trim());
			} else {
				recent = jobRepo.findTop30ByOrderByCreatedAtDesc();
			}

			List<BackgroundJobView> views = recent.stream()
					.map(j -> toView(j, j.getId() != null ? queuePosById.get(j.getId()) : null))
					.toList();

			return new BackgroundQueueSnapshot(activeAll.size(), runningCount, queuedCount, llmConcurrency, views);
		});
	}

	public BackgroundJobView getJobView(UUID jobId) {
		return inTransaction(() -> {
			Job job = jobRepo.findById(jobId)
					.orElseThrow(() -> new IllegalArgumentException("Background job not found: " + jobId));
			Integer pos = null;
			if (job.getStatus() == JobStatus.QUEUED) {
				List<Job> queueActive = jobRepo.findByQueueNameAndStatusInOrderByCreatedAtAsc(
						job.getQueueName(), ACTIVE_STATUSES);
				int computed = computeQueuePosition(queueActive, jobId);
				if (computed > 0) {
					pos = computed;
				}
			}
			return toView(job, pos);
		});
	}

	public Map<UUID, Integer> getActiveQueuePositions(String queueName) {
		return inTransaction(() -> {
			List<Job> active = jobRepo.findByQueueNameAndStatusInOrderByCreatedAtAsc(queueName, ACTIVE_STATUSES);
			Map<UUID, Integer> map = new LinkedHashMap<>();
			int pos = 0;
			for (Job j : active) {
				if (j.getStatus() == JobStatus.QUEUED && j.getId() != null) {
					pos++;
					map.put(j.getId(), pos);
				}
			}
			return map;
		});
	}

	private void scheduleDispatchAfterCommit(UUID jobId, String queueName) {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					submitToQueue(jobId, queueName);
				}
			});
		} else {
			submitToQueue(jobId, queueName);
		}
	}

	private void submitToQueue(UUID jobId, String queueName) {
		ExecutorService exec = executorsByQueue.computeIfAbsent(
				queueName,
				q -> createFifoExecutor("slm-job-" + q.toLowerCase(java.util.Locale.ROOT) + "-", defaultConcurrency));
		exec.execute(() -> processJob(jobId));
	}

	void processJob(UUID jobId) {
		@Nullable ClaimedJob claimed = inNullableTransaction(() -> {
			Job job = jobRepo.findById(jobId).orElse(null);
			if (job == null || job.getStatus() != JobStatus.QUEUED) {
				return null;
			}
			job.setStatus(JobStatus.RUNNING);
			job.setStartedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
			job.setProgressPercent(5);
			jobRepo.saveAndFlush(job);
			return new ClaimedJob(jobId, job.getJobType(), job.getQueueName());
		});
		if (claimed == null) {
			return;
		}

		JobHandler<?> handler = handlersByType.get(claimed.jobType());
		if (handler == null) {
			markFailed(jobId, null, "No registered JobHandler for job type: " + claimed.jobType());
			return;
		}

		try {
			// Execute handler OUTSIDE any DB transaction (safe for 15m LLM / OCR work)
			JobOutcome outcome = handler.execute(jobId);

			inTransactionVoid(() -> {
				Job job = jobRepo.findById(jobId).orElse(null);
				if (job == null || job.getStatus() == JobStatus.CANCELLED) {
					return;
				}
				job.setStatus(JobStatus.COMPLETED);
				job.setProgressPercent(outcome != null && outcome.progressPercent() != null ? outcome.progressPercent() : 100);
				if (outcome != null && outcome.message() != null && !outcome.message().isBlank()) {
					job.setMessage(outcome.message());
				}
				job.setFinishedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
				jobRepo.save(job);
			});
		} catch (Exception ex) {
			String cause = LearningPlanGeneratorService.describeException(ex);
			log.error("Background job {} ({}) failed: {}", jobId, claimed.jobType(), cause, ex);
			markFailed(jobId, handler, cause);
		}
	}

	private void markFailed(UUID jobId, @Nullable JobHandler<?> handler, String cause) {
		inTransactionVoid(() -> {
			Job job = jobRepo.findById(jobId).orElse(null);
			if (job == null) {
				return;
			}
			job.setStatus(JobStatus.FAILED);
			job.setMessage(cause);
			job.setFinishedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
			jobRepo.save(job);
		});
		if (handler != null) {
			try {
				handler.onFailed(jobId, cause);
			} catch (Exception hookEx) {
				log.warn("Job onFailed hook error for {}: {}", jobId, hookEx.getMessage());
			}
		}
	}

	@SuppressWarnings("unchecked")
	private BackgroundJobView toView(Job job, @Nullable Integer queuePosition) {
		@Nullable String resultUrl = null;
		JobHandler<?> handler = handlersByType.get(job.getJobType());
		if (handler != null && handler.getJobClass().isInstance(job)) {
			try {
				resultUrl = ((JobHandler<Job>) handler).resolveResultUrl(job);
			} catch (Exception ignored) {
				// Best-effort result URL resolution
			}
		}
		return new BackgroundJobView(
				Objects.requireNonNull(job.getId()),
				job.getJobType(),
				job.getQueueName(),
				job.getTitle(),
				job.getStatus(),
				queuePosition,
				job.getProgressPercent(),
				job.getElapsedSeconds(),
				job.getMessage(),
				resultUrl,
				job.getCreatedAt(),
				job.getStartedAt(),
				job.getFinishedAt());
	}

	public static int computeQueuePosition(List<? extends Job> activeOrdered, @Nullable UUID jobId) {
		if (jobId == null) {
			return 0;
		}
		int pos = 0;
		for (Job j : activeOrdered) {
			if (j.getStatus() == JobStatus.QUEUED) {
				pos++;
				if (jobId.equals(j.getId())) {
					return pos;
				}
			}
		}
		return 0;
	}

	private <T> T inTransaction(Supplier<T> action) {
		if (transactionManager != null) {
			TransactionTemplate tx = new TransactionTemplate(transactionManager);
			return Objects.requireNonNull(tx.execute(status -> action.get()));
		}
		return action.get();
	}

	private <T> @Nullable T inNullableTransaction(Supplier<@Nullable T> action) {
		if (transactionManager != null) {
			TransactionTemplate tx = new TransactionTemplate(transactionManager);
			return tx.execute(status -> action.get());
		}
		return action.get();
	}

	private void inTransactionVoid(Runnable action) {
		if (transactionManager != null) {
			TransactionTemplate tx = new TransactionTemplate(transactionManager);
			tx.executeWithoutResult(status -> action.run());
			return;
		}
		action.run();
	}
}
