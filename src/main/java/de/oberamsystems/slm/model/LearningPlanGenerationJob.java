package de.oberamsystems.slm.model;

import java.time.LocalDate;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "learning_plan_generation_job")
@DiscriminatorValue(LearningPlanGenerationJob.JOB_TYPE)
public class LearningPlanGenerationJob extends Job {

	public static final String JOB_TYPE = "LEARNING_PLAN";

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "course_id", nullable = false)
	private @Nullable Course course;

	@Column(name = "lecture_number")
	private @Nullable Integer lectureNumber;

	@Column(name = "lecture_note_id", columnDefinition = "uuid")
	private @Nullable UUID lectureNoteId;

	@Column(name = "existing_plan_id", columnDefinition = "uuid")
	private @Nullable UUID existingPlanId;

	@Column(name = "custom_title", columnDefinition = "TEXT")
	private @Nullable String customTitle;

	@Column(name = "custom_target_date")
	private @Nullable LocalDate customTargetDate;

	@Column(name = "use_ai", nullable = false)
	private boolean useAi = true;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "result_plan_id")
	private @Nullable LearningPlan resultPlan;

	@Column(name = "generation_mode", length = 30)
	private @Nullable String generationMode;

	@Column(name = "source_notes_count")
	private @Nullable Integer sourceNotesCount;

	@Column(name = "generated_topic_count")
	private @Nullable Integer generatedTopicCount;

	public LearningPlanGenerationJob() {
		super();
		setQueueName(Job.QUEUE_LLM);
	}

	@Override
	public String getJobTypeKey() {
		return JOB_TYPE;
	}

	public @Nullable Course getCourse() {
		return course;
	}

	public void setCourse(@Nullable Course course) {
		this.course = course;
	}

	public @Nullable Integer getLectureNumber() {
		return lectureNumber;
	}

	public void setLectureNumber(@Nullable Integer lectureNumber) {
		this.lectureNumber = lectureNumber;
	}

	public @Nullable UUID getLectureNoteId() {
		return lectureNoteId;
	}

	public void setLectureNoteId(@Nullable UUID lectureNoteId) {
		this.lectureNoteId = lectureNoteId;
	}

	public @Nullable UUID getExistingPlanId() {
		return existingPlanId;
	}

	public void setExistingPlanId(@Nullable UUID existingPlanId) {
		this.existingPlanId = existingPlanId;
	}

	public @Nullable String getCustomTitle() {
		return customTitle;
	}

	public void setCustomTitle(@Nullable String customTitle) {
		this.customTitle = customTitle;
	}

	public @Nullable LocalDate getCustomTargetDate() {
		return customTargetDate;
	}

	public void setCustomTargetDate(@Nullable LocalDate customTargetDate) {
		this.customTargetDate = customTargetDate;
	}

	public boolean isUseAi() {
		return useAi;
	}

	public void setUseAi(boolean useAi) {
		this.useAi = useAi;
	}

	public @Nullable LearningPlan getResultPlan() {
		return resultPlan;
	}

	public void setResultPlan(@Nullable LearningPlan resultPlan) {
		this.resultPlan = resultPlan;
	}

	public @Nullable String getGenerationMode() {
		return generationMode;
	}

	public void setGenerationMode(@Nullable String generationMode) {
		this.generationMode = generationMode;
	}

	public @Nullable Integer getSourceNotesCount() {
		return sourceNotesCount;
	}

	public void setSourceNotesCount(@Nullable Integer sourceNotesCount) {
		this.sourceNotesCount = sourceNotesCount;
	}

	public @Nullable Integer getGeneratedTopicCount() {
		return generatedTopicCount;
	}

	public void setGeneratedTopicCount(@Nullable Integer generatedTopicCount) {
		this.generatedTopicCount = generatedTopicCount;
	}
}
