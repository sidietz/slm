package de.oberamsystems.slm.model;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.annotations.UuidGenerator.Style;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

@Entity
@Table(name = "learning_plan")
public class LearningPlan {

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@Column(name = "title", nullable = false, columnDefinition = "TEXT")
	private String title = "";

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "course_id")
	private @Nullable Course course;

	@Column(name = "description", columnDefinition = "TEXT")
	private @Nullable String description;

	@Column(name = "target_date")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate targetDate;

	@Enumerated(EnumType.STRING)
	@JdbcType(value = PostgreSQLEnumJdbcType.class)
	@Column(name = "status", nullable = false)
	private StatusEnum status = StatusEnum.IN_PROGRESS;

	@Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	@Column(name = "last_updated", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime lastUpdated = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	@OneToMany(mappedBy = "learningPlan", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
	@OrderBy("sortOrder ASC, createdAt ASC")
	private List<LearningPlanTopic> topics = new ArrayList<>();

	public LearningPlan() {
	}

	public LearningPlan(String title, @Nullable Course course, @Nullable LocalDate targetDate, @Nullable String description) {
		this.title = title;
		this.course = course;
		this.targetDate = targetDate;
		this.description = description;
	}

	@PrePersist
	public void prePersist() {
		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		this.createdAt = now;
		this.lastUpdated = now;
		if (this.status == null) {
			this.status = StatusEnum.IN_PROGRESS;
		}
	}

	@PreUpdate
	public void preUpdate() {
		this.lastUpdated = OffsetDateTime.now(TimeZoneConfig.getZoneId());
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public @Nullable Course getCourse() {
		return course;
	}

	public void setCourse(@Nullable Course course) {
		this.course = course;
	}

	public @Nullable String getDescription() {
		return description;
	}

	public void setDescription(@Nullable String description) {
		this.description = description;
	}

	public @Nullable LocalDate getTargetDate() {
		return targetDate;
	}

	public void setTargetDate(@Nullable LocalDate targetDate) {
		this.targetDate = targetDate;
	}

	public StatusEnum getStatus() {
		return status;
	}

	public void setStatus(StatusEnum status) {
		this.status = status != null ? status : StatusEnum.IN_PROGRESS;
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

	public List<LearningPlanTopic> getTopics() {
		return topics;
	}

	public void setTopics(List<LearningPlanTopic> topics) {
		this.topics = topics;
	}

	public int getTotalTopicCount() {
		return topics.size();
	}

	public int getMasteredTopicCount() {
		int count = 0;
		for (LearningPlanTopic t : topics) {
			if (t.getStatus() == LearningTopicStatus.MASTERED) {
				count++;
			}
		}
		return count;
	}

	public int getProgressPercent() {
		if (topics.isEmpty()) {
			return status == StatusEnum.COMPLETED ? 100 : 0;
		}
		return (int) Math.round((getMasteredTopicCount() * 100.0) / topics.size());
	}

	public int getRemainingEstimatedMinutes() {
		int total = 0;
		for (LearningPlanTopic t : topics) {
			if (t.getStatus() != LearningTopicStatus.MASTERED && t.getEstimatedMinutes() != null) {
				total += t.getEstimatedMinutes();
			}
		}
		return total;
	}

	public @Nullable Long getDaysUntilTarget() {
		if (targetDate == null) {
			return null;
		}
		return ChronoUnit.DAYS.between(LocalDate.now(TimeZoneConfig.getZoneId()), targetDate);
	}
}
