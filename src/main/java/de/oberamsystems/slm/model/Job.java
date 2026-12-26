package de.oberamsystems.slm.model;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;
import org.hibernate.annotations.UuidGenerator.Style;
import org.jspecify.annotations.Nullable;

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorColumn;
import jakarta.persistence.DiscriminatorType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "job")
@Inheritance(strategy = InheritanceType.JOINED)
@DiscriminatorColumn(name = "job_type", discriminatorType = DiscriminatorType.STRING)
public abstract class Job {

	public static final String QUEUE_LLM = "LLM";
	public static final String QUEUE_DEFAULT = "DEFAULT";

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@Column(name = "job_type", insertable = false, updatable = false, length = 40)
	private @Nullable String jobType;

	@Column(name = "queue_name", nullable = false, length = 30)
	private String queueName = QUEUE_LLM;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private JobStatus status = JobStatus.QUEUED;

	@Column(name = "title", columnDefinition = "TEXT")
	private @Nullable String title;

	@Column(name = "progress_percent")
	private @Nullable Integer progressPercent;

	@Column(name = "message", columnDefinition = "TEXT")
	private @Nullable String message;

	@Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	@Column(name = "started_at", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime startedAt;

	@Column(name = "finished_at", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime finishedAt;

	protected Job() {
	}

	@PrePersist
	public void prePersist() {
		if (this.createdAt == null) {
			this.createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		}
		if (this.status == null) {
			this.status = JobStatus.QUEUED;
		}
		if (this.queueName == null || this.queueName.isBlank()) {
			this.queueName = QUEUE_LLM;
		}
	}

	public abstract String getJobTypeKey();

	public long getElapsedSeconds() {
		OffsetDateTime start = startedAt != null ? startedAt : createdAt;
		OffsetDateTime end = finishedAt != null ? finishedAt : OffsetDateTime.now(TimeZoneConfig.getZoneId());
		long secs = Duration.between(start, end).toSeconds();
		return Math.max(0L, secs);
	}

	public boolean isActive() {
		return status != null && status.isActive();
	}

	public boolean isTerminal() {
		return status != null && status.isTerminal();
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public String getJobType() {
		return jobType != null ? jobType : getJobTypeKey();
	}

	public String getQueueName() {
		return queueName;
	}

	public void setQueueName(String queueName) {
		this.queueName = (queueName != null && !queueName.isBlank()) ? queueName.trim() : QUEUE_LLM;
	}

	public JobStatus getStatus() {
		return status;
	}

	public void setStatus(JobStatus status) {
		this.status = status != null ? status : JobStatus.QUEUED;
	}

	public @Nullable String getTitle() {
		return title;
	}

	public void setTitle(@Nullable String title) {
		this.title = title;
	}

	public @Nullable Integer getProgressPercent() {
		return progressPercent;
	}

	public void setProgressPercent(@Nullable Integer progressPercent) {
		if (progressPercent != null) {
			this.progressPercent = Math.max(0, Math.min(100, progressPercent));
		} else {
			this.progressPercent = null;
		}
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
