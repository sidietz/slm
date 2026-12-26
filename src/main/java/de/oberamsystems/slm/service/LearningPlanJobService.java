package de.oberamsystems.slm.service;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.Course;
import de.oberamsystems.slm.model.CourseRepository;
import de.oberamsystems.slm.model.Job;
import de.oberamsystems.slm.model.JobStatus;
import de.oberamsystems.slm.model.LearningPlan;
import de.oberamsystems.slm.model.LearningPlanGenerationJob;
import de.oberamsystems.slm.model.LearningPlanGenerationJobRepository;
import de.oberamsystems.slm.model.LectureNote;
import de.oberamsystems.slm.model.LectureNoteRepository;
import de.oberamsystems.slm.service.job.JobExecutionService;

/**
 * Domain facade for Learning Plan generation jobs backed by the unified
 * polymorphic {@link JobExecutionService} (ADR 053 & ADR 055).
 */
@Service
public class LearningPlanJobService {

	private static final List<JobStatus> ACTIVE_STATUSES = JobExecutionService.ACTIVE_STATUSES;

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
			JobStatus status,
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

	private final LearningPlanGenerationJobRepository jobRepo;
	private final CourseRepository courseRepo;
	private final LectureNoteRepository lectureNoteRepo;
	private final JobExecutionService jobExecutionService;
	private final @Nullable PlatformTransactionManager transactionManager;

	@Autowired
	public LearningPlanJobService(
			LearningPlanGenerationJobRepository jobRepo,
			CourseRepository courseRepo,
			LectureNoteRepository lectureNoteRepo,
			JobExecutionService jobExecutionService,
			PlatformTransactionManager transactionManager) {
		this(jobRepo, courseRepo, lectureNoteRepo, jobExecutionService, (PlatformTransactionManager) transactionManager, true);
	}

	LearningPlanJobService(
			LearningPlanGenerationJobRepository jobRepo,
			CourseRepository courseRepo,
			LectureNoteRepository lectureNoteRepo,
			JobExecutionService jobExecutionService,
			@Nullable PlatformTransactionManager transactionManager,
			boolean unusedMarker) {
		this.jobRepo = jobRepo;
		this.courseRepo = courseRepo;
		this.lectureNoteRepo = lectureNoteRepo;
		this.jobExecutionService = jobExecutionService;
		this.transactionManager = transactionManager;
	}

	public int getMaxConcurrency() {
		return jobExecutionService.getLlmConcurrency();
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
			Map<UUID, Integer> globalPositions = jobExecutionService.getActiveQueuePositions(Job.QUEUE_LLM);
			for (LearningPlanGenerationJob existing : activeJobs) {
				if (matchesTarget(existing, courseId, lectureNumber, lectureNoteId, existingPlanId)) {
					int pos = existing.getId() != null ? globalPositions.getOrDefault(existing.getId(), 0) : 0;
					return new EnqueueResult(existing, pos, true);
				}
			}

			LearningPlanGenerationJob job = new LearningPlanGenerationJob();
			job.setCourse(course);
			job.setLectureNumber(lectureNumber);
			job.setLectureNoteId(lectureNoteId);
			job.setExistingPlanId(existingPlanId);
			String cleanCustomTitle = customTitle != null && !customTitle.isBlank() ? customTitle.trim() : null;
			job.setCustomTitle(cleanCustomTitle);
			job.setCustomTargetDate(customTargetDate);
			job.setUseAi(useAi);
			job.setQueueName(Job.QUEUE_LLM);
			job.setTitle(cleanCustomTitle != null ? cleanCustomTitle
					: ("Learning Plan: " + course.getTitle()
							+ (lectureNumber != null ? " (Lecture #" + lectureNumber + ")" : "")));
			job.setStatus(JobStatus.QUEUED);
			job.setCreatedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));

			JobExecutionService.EnqueuedJob<LearningPlanGenerationJob> enqueued = jobExecutionService.enqueue(job);
			return new EnqueueResult(enqueued.job(), enqueued.queuePosition(), false);
		});
		return res;
	}

	public LearningPlanGenerationJob cancelJob(UUID jobId) {
		jobExecutionService.cancelJob(jobId);
		return inTransaction(() -> jobRepo.findWithDetailsById(jobId)
				.orElseThrow(() -> new IllegalArgumentException("Generation job not found: " + jobId)));
	}

	public QueueSnapshot getQueueSnapshot(@Nullable Long courseId) {
		return inTransaction(() -> {
			List<LearningPlanGenerationJob> activeLp = jobRepo.findByStatusInOrderByCreatedAtAsc(ACTIVE_STATUSES);
			Map<UUID, Integer> queuePosById = jobExecutionService.getActiveQueuePositions(Job.QUEUE_LLM);
			int runningCount = 0;
			int queuedCount = 0;
			for (LearningPlanGenerationJob j : activeLp) {
				if (j.getStatus() == JobStatus.RUNNING) {
					runningCount++;
				} else if (j.getStatus() == JobStatus.QUEUED) {
					queuedCount++;
				}
			}

			List<LearningPlanGenerationJob> list = courseId != null
					? jobRepo.findTop10ByCourseIdOrderByCreatedAtDesc(courseId)
					: jobRepo.findTop15ByOrderByCreatedAtDesc();

			List<JobView> views = list.stream()
					.map(j -> toJobView(j, j.getId() != null ? queuePosById.get(j.getId()) : null))
					.toList();

			return new QueueSnapshot(activeLp.size(), runningCount, queuedCount, getMaxConcurrency(), views);
		});
	}

	public JobView getJobView(UUID jobId) {
		return inTransaction(() -> {
			LearningPlanGenerationJob job = jobRepo.findWithDetailsById(jobId)
					.orElseThrow(() -> new IllegalArgumentException("Generation job not found: " + jobId));
			Integer pos = null;
			if (job.getStatus() == JobStatus.QUEUED && job.getId() != null) {
				pos = jobExecutionService.getActiveQueuePositions(Job.QUEUE_LLM).get(job.getId());
			}
			return toJobView(job, pos);
		});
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
}
