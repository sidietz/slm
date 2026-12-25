package de.oberamsystems.slm.model;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;
import org.hibernate.annotations.UuidGenerator.Style;
import org.jspecify.annotations.Nullable;

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "learning_plan_generation_job")
public class LearningPlanGenerationJob {

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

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

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private LearningPlanJobStatus status = LearningPlanJobStatus.QUEUED;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "result_plan_id")
	private @Nullable LearningPlan resultPlan;

	@Column(name = "generation_mode", length = 30)
	private @Nullable String generationMode;

	@Column(name = "source_notes_count")
	private @Nullable Integer sourceNotesCount;

	@Column(name = "generated_topic_count")
	private @Nullable Integer generatedTopicCount;

	@Column(name = "message", columnDefinition = "TEXT")
	private @Nullable String message;

	@Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	@Column(name = "started_at", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime startedAt;

	@Column(name = "finished_at", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime finishedAt;

	public LearningPlanGenerationJob() {
	}

	@PrePersist
	public void prePersist() {
		if (this.createdAt == null) {
			this.createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		}
		if (this.status == null) {
			this.status = LearningPlanJobStatus.QUEUED;
		}
	}

	public long getElapsedSeconds() {
		OffsetDateTime start = startedAt != null ? startedAt : createdAt;
		OffsetDateTime end = finishedAt != null ? finishedAt : OffsetDateTime.now(TimeZoneConfig.getZoneId());
		long secs = Duration.between(start, end).toSeconds();
		return Math.max(0L, secs);
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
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

	public LearningPlanJobStatus getStatus() {
		return status;
	}

	public void setStatus(LearningPlanJobStatus status) {
		this.status = status != null ? status : LearningPlanJobStatus.QUEUED;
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

	public @Nullable String getMessage() {
		return message;
	}

	public void setMessage(@Nullable String message) {
		this.message = message;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(OffsetDateTime createdAt) {
		this.createdAt = createdAt;
	}

	public @Nullable OffsetDateTime getStartedAt() {
		return startedAt;
	}

	public void setStartedAt(@Nullable OffsetDateTime startedAt) {
		this.startedAt = startedAt;
	}

	public @Nullable OffsetDateTime getFinishedAt() {
		return finishedAt;
	}

	public void setFinishedAt(@Nullable OffsetDateTime finishedAt) {
		this.finishedAt = finishedAt;
	}
}
