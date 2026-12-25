package de.oberamsystems.slm.service;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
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
import de.oberamsystems.slm.model.Course;
import de.oberamsystems.slm.model.CourseRepository;
import de.oberamsystems.slm.model.LearningPlan;
import de.oberamsystems.slm.model.LearningPlanGenerationJob;
import de.oberamsystems.slm.model.LearningPlanGenerationJobRepository;
import de.oberamsystems.slm.model.LearningPlanJobStatus;
import de.oberamsystems.slm.model.LectureNote;
import de.oberamsystems.slm.model.LectureNoteRepository;
import de.oberamsystems.slm.service.LearningPlanGeneratorService.GenerationMode;
import de.oberamsystems.slm.service.LearningPlanGeneratorService.GenerationResult;
import jakarta.annotation.PreDestroy;

@Service
public class LearningPlanJobService {

	private static final Logger log = LoggerFactory.getLogger(LearningPlanJobService.class);
	private static final List<LearningPlanJobStatus> ACTIVE_STATUSES = List.of(
			LearningPlanJobStatus.QUEUED, LearningPlanJobStatus.RUNNING);

	public record EnqueueResult(
			LearningPlanGenerationJob job,
			int queuePosition,
			boolean alreadyActive) {
	}

	public record JobView(
			UUID id,
			Long courseId,
			String courseTitle,
			@Nullable Integer lectureNumber,
			@Nullable UUID lectureNoteId,
			@Nullable UUID existingPlanId,
			@Nullable String customTitle,
			boolean useAi,
			LearningPlanJobStatus status,
			@Nullable Integer queuePosition,
			long elapsedSeconds,
			@Nullable UUID resultPlanId,
			@Nullable String resultPlanTitle,
			@Nullable String generationMode,
			@Nullable Integer sourceNotesCount,
			@Nullable Integer generatedTopicCount,
			@Nullable String message,
			OffsetDateTime createdAt,
			@Nullable OffsetDateTime startedAt,
			@Nullable OffsetDateTime finishedAt) {
	}

	public record QueueSnapshot(
			int activeCount,
			int runningCount,
			int queuedCount,
			int maxConcurrency,
			List<JobView> jobs) {
	}

	private record ClaimedJobPayload(
			UUID jobId,
			Long courseId,
			@Nullable Integer lectureNumber,
			@Nullable UUID lectureNoteId,
			@Nullable String customTitle,
			@Nullable LocalDate customTargetDate,
			@Nullable UUID existingPlanId,
			boolean useAi) {
	}

	private final LearningPlanGenerationJobRepository jobRepo;
	private final CourseRepository courseRepo;
	private final LectureNoteRepository lectureNoteRepo;
	private final LearningPlanGeneratorService generatorService;
	private final @Nullable PlatformTransactionManager transactionManager;
	private final int maxConcurrency;
	private final ExecutorService executor;

	@Autowired
	public LearningPlanJobService(
			LearningPlanGenerationJobRepository jobRepo,
			CourseRepository courseRepo,
			LectureNoteRepository lectureNoteRepo,
			LearningPlanGeneratorService generatorService,
			PlatformTransactionManager transactionManager,
			@Value("${slm.learning-plan.generation-concurrency:1}") int generationConcurrency) {
		this(jobRepo, courseRepo, lectureNoteRepo, generatorService, (PlatformTransactionManager) transactionManager,
				generationConcurrency, null);
	}

	LearningPlanJobService(
			LearningPlanGenerationJobRepository jobRepo,
			CourseRepository courseRepo,
			LectureNoteRepository lectureNoteRepo,
			LearningPlanGeneratorService generatorService,
			@Nullable PlatformTransactionManager transactionManager,
			int generationConcurrency,
			@Nullable ExecutorService customExecutor) {
		this.jobRepo = jobRepo;
		this.courseRepo = courseRepo;
		this.lectureNoteRepo = lectureNoteRepo;
		this.generatorService = generatorService;
		this.transactionManager = transactionManager;
		this.maxConcurrency = Math.max(1, generationConcurrency);
		this.executor = customExecutor != null ? customExecutor : createFifoExecutor(this.maxConcurrency);
	}

	private static ExecutorService createFifoExecutor(int concurrency) {
		AtomicInteger threadNum = new AtomicInteger(1);
		ThreadFactory factory = runnable -> {
			Thread t = new Thread(runnable, "lp-gen-worker-" + threadNum.getAndIncrement());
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

	@EventListener(ApplicationReadyEvent.class)
	public void recoverJobsOnStartup() {
		List<UUID> toRequeue = inTransaction(() -> {
			List<LearningPlanGenerationJob> active = jobRepo.findByStatusInOrderByCreatedAtAsc(ACTIVE_STATUSES);
			List<UUID> queuedIds = new ArrayList<>();
			OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId());
			for (LearningPlanGenerationJob job : active) {
				if (job.getStatus() == LearningPlanJobStatus.RUNNING) {
					job.setStatus(LearningPlanJobStatus.FAILED);
					job.setFinishedAt(now);
					job.setMessage("Interrupted by application restart.");
					jobRepo.save(job);
				} else if (job.getStatus() == LearningPlanJobStatus.QUEUED && job.getId() != null) {
					queuedIds.add(job.getId());
				}
			}
			return queuedIds;
		});
		if (!toRequeue.isEmpty()) {
			log.info("Re-queuing {} pending learning plan generation job(s) after startup.", toRequeue.size());
			for (UUID jobId : toRequeue) {
				submitToWorker(jobId);
			}
		}
	}

	@PreDestroy
	public void shutdown() {
		executor.shutdownNow();
	}

	public int getMaxConcurrency() {
		return maxConcurrency;
	}

	public EnqueueResult enqueueJob(
			Long courseId,
			@Nullable Integer lectureNumber,
			@Nullable UUID lectureNoteId,
			@Nullable String customTitle,
			@Nullable LocalDate customTargetDate,
			@Nullable UUID existingPlanId,
			boolean useAi) {

		EnqueueResult res = inTransaction(() -> {
			Course course = courseRepo.findById(courseId)
					.orElseThrow(() -> new IllegalArgumentException("Course not found: " + courseId));

			validateNotesPresent(course, courseId, lectureNumber, lectureNoteId);

			// Deduplicate identical active job for the same course/lecture/plan target
			List<LearningPlanGenerationJob> activeJobs = jobRepo.findByStatusInOrderByCreatedAtAsc(ACTIVE_STATUSES);
			for (LearningPlanGenerationJob existing : activeJobs) {
				if (matchesTarget(existing, courseId, lectureNumber, lectureNoteId, existingPlanId)) {
					int pos = computeQueuePosition(activeJobs, existing.getId());
					return new EnqueueResult(existing, pos, true);
				}
			}

			LearningPlanGenerationJob job = new LearningPlanGenerationJob();
			job.setCourse(course);
			job.setLectureNumber(lectureNumber);
			job.setLectureNoteId(lectureNoteId);
			job.setExistingPlanId(existingPlanId);
			job.setCustomTitle(customTitle != null && !customTitle.isBlank() ? customTitle.trim() : null);
			job.setCustomTargetDate(customTargetDate);
			job.setUseAi(useAi);
			job.setStatus(LearningPlanJobStatus.QUEUED);
			job.setCreatedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));

			LearningPlanGenerationJob saved = jobRepo.saveAndFlush(job);
			List<LearningPlanGenerationJob> updatedActive = new ArrayList<>(activeJobs);
			updatedActive.add(saved);
			int pos = computeQueuePosition(updatedActive, saved.getId());
			return new EnqueueResult(saved, pos, false);
		});

		if (!res.alreadyActive() && res.job().getId() != null) {
			UUID jobId = res.job().getId();
			scheduleDispatchAfterCommit(jobId);
		}
		return res;
	}

	public LearningPlanGenerationJob cancelJob(UUID jobId) {
		return inTransaction(() -> {
			LearningPlanGenerationJob job = jobRepo.findWithDetailsById(jobId)
					.orElseThrow(() -> new IllegalArgumentException("Generation job not found: " + jobId));
			if (job.getStatus() == LearningPlanJobStatus.RUNNING) {
				throw new IllegalStateException("Job is already running and cannot be cancelled.");
			}
			if (job.getStatus() != LearningPlanJobStatus.QUEUED) {
				throw new IllegalStateException("Job has already finished (" + job.getStatus() + ").");
			}
			job.setStatus(LearningPlanJobStatus.CANCELLED);
			job.setFinishedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
			job.setMessage("Cancelled while waiting in queue.");
			return jobRepo.save(job);
		});
	}

	public QueueSnapshot getQueueSnapshot(@Nullable Long courseId) {
		return inTransaction(() -> {
			List<LearningPlanGenerationJob> activeAll = jobRepo.findByStatusInOrderByCreatedAtAsc(ACTIVE_STATUSES);
			Map<UUID, Integer> queuePosById = new HashMap<>();
			int runningCount = 0;
			int queuedIndex = 0;
			for (LearningPlanGenerationJob j : activeAll) {
				if (j.getStatus() == LearningPlanJobStatus.RUNNING) {
					runningCount++;
				} else if (j.getStatus() == LearningPlanJobStatus.QUEUED && j.getId() != null) {
					queuedIndex++;
					queuePosById.put(j.getId(), queuedIndex);
				}
			}

			List<LearningPlanGenerationJob> list = courseId != null
					? jobRepo.findTop10ByCourseIdOrderByCreatedAtDesc(courseId)
					: jobRepo.findTop15ByOrderByCreatedAtDesc();

			List<JobView> views = list.stream()
					.map(j -> toJobView(j, j.getId() != null ? queuePosById.get(j.getId()) : null))
					.toList();

			return new QueueSnapshot(activeAll.size(), runningCount, queuedIndex, maxConcurrency, views);
		});
	}

	public JobView getJobView(UUID jobId) {
		return inTransaction(() -> {
			LearningPlanGenerationJob job = jobRepo.findWithDetailsById(jobId)
					.orElseThrow(() -> new IllegalArgumentException("Generation job not found: " + jobId));
			Integer pos = null;
			if (job.getStatus() == LearningPlanJobStatus.QUEUED) {
				List<LearningPlanGenerationJob> active = jobRepo.findByStatusInOrderByCreatedAtAsc(ACTIVE_STATUSES);
				int computed = computeQueuePosition(active, jobId);
				if (computed > 0) {
					pos = computed;
				}
			}
			return toJobView(job, pos);
		});
	}

	private void scheduleDispatchAfterCommit(UUID jobId) {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					submitToWorker(jobId);
				}
			});
		} else {
			submitToWorker(jobId);
		}
	}

	private void submitToWorker(UUID jobId) {
		executor.execute(() -> processJob(jobId));
	}

	void processJob(UUID jobId) {
		@Nullable ClaimedJobPayload payload = inNullableTransaction(() -> {
			LearningPlanGenerationJob job = jobRepo.findWithDetailsById(jobId).orElse(null);
			if (job == null || job.getStatus() != LearningPlanJobStatus.QUEUED) {
				return null;
			}
			Course course = job.getCourse();
			if (course == null || course.getId() == null) {
				job.setStatus(LearningPlanJobStatus.FAILED);
				job.setFinishedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
				job.setMessage("Course was deleted before job started.");
				jobRepo.save(job);
				return null;
			}
			job.setStatus(LearningPlanJobStatus.RUNNING);
			job.setStartedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
			jobRepo.saveAndFlush(job);
			return new ClaimedJobPayload(
					jobId,
					course.getId(),
					job.getLectureNumber(),
					job.getLectureNoteId(),
					job.getCustomTitle(),
					job.getCustomTargetDate(),
					job.getExistingPlanId(),
					job.isUseAi());
		});

		if (payload == null) {
			return;
		}

		try {
			GenerationResult result = generatorService.generateFromLectureNotes(
					payload.courseId(),
					payload.lectureNumber(),
					payload.lectureNoteId(),
					payload.customTitle(),
					payload.customTargetDate(),
					payload.existingPlanId(),
					payload.useAi());

			inTransactionVoid(() -> {
				LearningPlanGenerationJob job = jobRepo.findById(jobId).orElse(null);
				if (job == null) {
					return;
				}
				job.setStatus(LearningPlanJobStatus.COMPLETED);
				job.setResultPlan(result.plan());
				job.setGenerationMode(result.mode().name());
				job.setSourceNotesCount(result.sourceNotesCount());
				job.setGeneratedTopicCount(result.generatedTopics().size());
				String modeLabel = result.mode() == GenerationMode.AI ? "AI synthesis" : "structured note extraction";
				String msg = String.format("Generated %d topic(s) from %d note(s) via %s.",
						result.generatedTopics().size(), result.sourceNotesCount(), modeLabel);
				if (payload.useAi() && result.mode() == GenerationMode.STRUCTURED_FALLBACK
						&& result.fallbackReason() != null && !result.fallbackReason().isBlank()) {
					msg += " " + result.fallbackReason();
				}
				job.setMessage(msg);
				job.setFinishedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
				jobRepo.save(job);
			});
		} catch (Exception ex) {
			String cause = LearningPlanGeneratorService.describeException(ex);
			log.error("Learning plan generation job {} failed: {}", jobId, cause, ex);
			inTransactionVoid(() -> {
				LearningPlanGenerationJob job = jobRepo.findById(jobId).orElse(null);
				if (job == null) {
					return;
				}
				job.setStatus(LearningPlanJobStatus.FAILED);
				job.setMessage(cause);
				job.setFinishedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
				jobRepo.save(job);
			});
		}
	}

	private void validateNotesPresent(
			Course course,
			Long courseId,
			@Nullable Integer lectureNumber,
			@Nullable UUID lectureNoteId) {
		if (lectureNoteId != null) {
			LectureNote single = lectureNoteRepo.findById(lectureNoteId)
					.orElseThrow(() -> new IllegalArgumentException("Lecture note not found: " + lectureNoteId));
			if (single.getCourse() == null || !courseId.equals(single.getCourse().getId())) {
				throw new IllegalArgumentException("Lecture note " + lectureNoteId + " does not belong to course " + courseId);
			}
			return;
		}
		List<LectureNote> notes = lectureNoteRepo.findByCourseIdOrderByLectureNumberAsc(courseId);
		boolean anyMatch = lectureNumber == null
				? !notes.isEmpty()
				: notes.stream().anyMatch(n -> lectureNumber.equals(n.getLectureNumber()));
		if (!anyMatch) {
			throw new IllegalStateException(
					"No recorded lecture notes found for course '" + course.getTitle() + "'"
							+ (lectureNumber != null ? " (Lecture #" + lectureNumber + ")" : "") + ".");
		}
	}

	private static boolean matchesTarget(
			LearningPlanGenerationJob job,
			Long courseId,
			@Nullable Integer lectureNumber,
			@Nullable UUID lectureNoteId,
			@Nullable UUID existingPlanId) {
		Long jobCourseId = job.getCourse() != null ? job.getCourse().getId() : null;
		return Objects.equals(jobCourseId, courseId)
				&& Objects.equals(job.getLectureNumber(), lectureNumber)
				&& Objects.equals(job.getLectureNoteId(), lectureNoteId)
				&& Objects.equals(job.getExistingPlanId(), existingPlanId);
	}

	private static int computeQueuePosition(List<LearningPlanGenerationJob> activeOrdered, @Nullable UUID jobId) {
		if (jobId == null) {
			return 0;
		}
		int pos = 0;
		for (LearningPlanGenerationJob j : activeOrdered) {
			if (j.getStatus() == LearningPlanJobStatus.QUEUED) {
				pos++;
				if (jobId.equals(j.getId())) {
					return pos;
				}
			}
		}
		return 0;
	}

	private static JobView toJobView(LearningPlanGenerationJob j, @Nullable Integer queuePosition) {
		Course c = j.getCourse();
		LearningPlan resultPlan = j.getResultPlan();
		return new JobView(
				Objects.requireNonNull(j.getId()),
				c != null && c.getId() != null ? c.getId() : 0L,
				c != null ? c.getTitle() : "Course",
				j.getLectureNumber(),
				j.getLectureNoteId(),
				j.getExistingPlanId(),
				j.getCustomTitle(),
				j.isUseAi(),
				j.getStatus(),
				queuePosition,
				j.getElapsedSeconds(),
				resultPlan != null ? resultPlan.getId() : null,
				resultPlan != null ? resultPlan.getTitle() : null,
				j.getGenerationMode(),
				j.getSourceNotesCount(),
				j.getGeneratedTopicCount(),
				j.getMessage(),
				j.getCreatedAt(),
				j.getStartedAt(),
				j.getFinishedAt());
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
