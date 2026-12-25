package de.oberamsystems.slm.model;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;
import org.hibernate.annotations.UuidGenerator.Style;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;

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
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

@Entity
@Table(name = "learning_plan_topic")
public class LearningPlanTopic {

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "learning_plan_id", nullable = false)
	private @Nullable LearningPlan learningPlan;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "lecture_note_id")
	private @Nullable LectureNote lectureNote;

	@Column(name = "title", nullable = false, columnDefinition = "TEXT")
	private String title = "";

	@Column(name = "details", columnDefinition = "TEXT")
	private @Nullable String details;

	@Column(name = "sort_order", nullable = false)
	private int sortOrder = 0;

	@Column(name = "priority", nullable = false)
	private short priority = 3;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private LearningTopicStatus status = LearningTopicStatus.TODO;

	@Column(name = "estimated_minutes")
	private @Nullable Integer estimatedMinutes;

	@Column(name = "target_date")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate targetDate;

	@Column(name = "last_reviewed_at", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime lastReviewedAt;

	@Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	@Column(name = "last_updated", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime lastUpdated = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	public LearningPlanTopic() {
	}

	@PrePersist
	public void prePersist() {
		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		this.createdAt = now;
		this.lastUpdated = now;
		if (this.status == null) {
			this.status = LearningTopicStatus.TODO;
		}
		this.priority = clampPriority(this.priority);
	}

	@PreUpdate
	public void preUpdate() {
		this.lastUpdated = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		this.priority = clampPriority(this.priority);
	}

	private static short clampPriority(short p) {
		if (p < 1) {
			return 1;
		}
		if (p > 5) {
			return 5;
		}
		return p;
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public @Nullable LearningPlan getLearningPlan() {
		return learningPlan;
	}

	public void setLearningPlan(@Nullable LearningPlan learningPlan) {
		this.learningPlan = learningPlan;
	}

	public @Nullable LectureNote getLectureNote() {
		return lectureNote;
	}

	public void setLectureNote(@Nullable LectureNote lectureNote) {
		this.lectureNote = lectureNote;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public @Nullable String getDetails() {
		return details;
	}

	public void setDetails(@Nullable String details) {
		this.details = details;
	}

	public int getSortOrder() {
		return sortOrder;
	}

	public void setSortOrder(int sortOrder) {
		this.sortOrder = sortOrder;
	}

	public short getPriority() {
		return priority;
	}

	public void setPriority(short priority) {
		this.priority = clampPriority(priority);
	}

	public LearningTopicStatus getStatus() {
		return status;
	}

	public void setStatus(LearningTopicStatus status) {
		this.status = status != null ? status : LearningTopicStatus.TODO;
	}

	public @Nullable Integer getEstimatedMinutes() {
		return estimatedMinutes;
	}

	public void setEstimatedMinutes(@Nullable Integer estimatedMinutes) {
		this.estimatedMinutes = (estimatedMinutes != null && estimatedMinutes >= 0) ? estimatedMinutes : null;
	}

	public @Nullable LocalDate getTargetDate() {
		return targetDate;
	}

	public void setTargetDate(@Nullable LocalDate targetDate) {
		this.targetDate = targetDate;
	}

	public @Nullable OffsetDateTime getLastReviewedAt() {
		return lastReviewedAt;
	}

	public void setLastReviewedAt(@Nullable OffsetDateTime lastReviewedAt) {
		this.lastReviewedAt = lastReviewedAt;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(OffsetDateTime createdAt) {
		this.createdAt = createdAt;
	}

	public OffsetDateTime getLastUpdated() {
		return lastUpdated;
	}

	public void setLastUpdated(OffsetDateTime lastUpdated) {
		this.lastUpdated = lastUpdated;
	}
}
