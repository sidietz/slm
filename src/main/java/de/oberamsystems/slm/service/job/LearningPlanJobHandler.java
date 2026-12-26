package de.oberamsystems.slm.service.job;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import de.oberamsystems.slm.model.Course;
import de.oberamsystems.slm.model.LearningPlan;
import de.oberamsystems.slm.model.LearningPlanGenerationJob;
import de.oberamsystems.slm.model.LearningPlanGenerationJobRepository;
import de.oberamsystems.slm.service.LearningPlanGeneratorService;
import de.oberamsystems.slm.service.LearningPlanGeneratorService.GenerationMode;
import de.oberamsystems.slm.service.LearningPlanGeneratorService.GenerationResult;

@Component
public class LearningPlanJobHandler implements JobHandler<LearningPlanGenerationJob> {

	private record Payload(
			Long courseId,
			@Nullable Integer lectureNumber,
			@Nullable UUID lectureNoteId,
			@Nullable String customTitle,
			@Nullable LocalDate customTargetDate,
			@Nullable UUID existingPlanId,
			boolean useAi) {
	}

	private final LearningPlanGenerationJobRepository jobRepo;
	private final LearningPlanGeneratorService generatorService;
	private final @Nullable PlatformTransactionManager transactionManager;

	public LearningPlanJobHandler(
			LearningPlanGenerationJobRepository jobRepo,
			LearningPlanGeneratorService generatorService,
			@Nullable PlatformTransactionManager transactionManager) {
		this.jobRepo = jobRepo;
		this.generatorService = generatorService;
		this.transactionManager = transactionManager;
	}

	@Override
	public Class<LearningPlanGenerationJob> getJobClass() {
		return LearningPlanGenerationJob.class;
	}

	@Override
	public String getJobType() {
		return LearningPlanGenerationJob.JOB_TYPE;
	}

	@Override
	public JobOutcome execute(UUID jobId) throws Exception {
		@Nullable Payload payload = loadPayload(jobId);
		if (payload == null) {
			throw new IllegalStateException("Course was deleted before learning plan generation started.");
		}

		// Transaction-free LLM + note synthesis call
		GenerationResult result = generatorService.generateFromLectureNotes(
				payload.courseId(),
				payload.lectureNumber(),
				payload.lectureNoteId(),
				payload.customTitle(),
				payload.customTargetDate(),
				payload.existingPlanId(),
				payload.useAi());

		String modeLabel = result.mode() == GenerationMode.AI ? "AI synthesis" : "structured note extraction";
		String msg = String.format("Generated %d topic(s) from %d note(s) via %s.",
				result.generatedTopics().size(), result.sourceNotesCount(), modeLabel);
		if (payload.useAi() && result.mode() == GenerationMode.STRUCTURED_FALLBACK
				&& result.fallbackReason() != null && !result.fallbackReason().isBlank()) {
			msg += " " + result.fallbackReason();
		}

		saveResult(jobId, result);
		return JobOutcome.completed(msg);
	}

	@Override
	public @Nullable String resolveResultUrl(LearningPlanGenerationJob job) {
		LearningPlan plan = job.getResultPlan();
		if (plan != null && plan.getId() != null) {
			return "/learning-plans/" + plan.getId();
		}
		Course course = job.getCourse();
		if (course != null && course.getId() != null) {
			return "/courses/" + course.getId();
		}
		return "/learning-plans";
	}

	private @Nullable Payload loadPayload(UUID jobId) {
		if (transactionManager != null) {
			TransactionTemplate tx = new TransactionTemplate(transactionManager);
			tx.setReadOnly(true);
			Optional<Payload> opt = tx.execute(status -> Optional.ofNullable(extractPayload(jobId)));
			return opt != null ? opt.orElse(null) : null;
		}
		return extractPayload(jobId);
	}

	private @Nullable Payload extractPayload(UUID jobId) {
		LearningPlanGenerationJob job = jobRepo.findWithDetailsById(jobId).orElse(null);
		if (job == null || job.getCourse() == null || job.getCourse().getId() == null) {
			return null;
		}
		return new Payload(
				job.getCourse().getId(),
				job.getLectureNumber(),
				job.getLectureNoteId(),
				job.getCustomTitle(),
				job.getCustomTargetDate(),
				job.getExistingPlanId(),
				job.isUseAi());
	}

	private void saveResult(UUID jobId, GenerationResult result) {
		Runnable saver = () -> jobRepo.findById(jobId).ifPresent(job -> {
			job.setResultPlan(result.plan());
			job.setGenerationMode(result.mode().name());
			job.setSourceNotesCount(result.sourceNotesCount());
			job.setGeneratedTopicCount(result.generatedTopics().size());
			jobRepo.save(job);
		});
		if (transactionManager != null) {
			new TransactionTemplate(transactionManager).executeWithoutResult(status -> saver.run());
		} else {
			saver.run();
		}
	}
}
