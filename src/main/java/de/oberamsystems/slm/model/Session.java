package de.oberamsystems.slm.model;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import de.oberamsystems.slm.config.TimeZoneConfig;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.annotations.UuidGenerator.Style;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Type;
import org.hibernate.generator.EventType;

import io.hypersistence.utils.hibernate.type.interval.PostgreSQLIntervalType;
import jakarta.persistence.*;

@Entity
@Table(name = "session")
@Inheritance(strategy = InheritanceType.JOINED)
@DiscriminatorColumn(name = "session_type", discriminatorType = DiscriminatorType.STRING)
public abstract class Session {

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@Column(name = "status", columnDefinition = "TEXT")
	private String status = "COMPLETED";

	@Column(name = "starttime", columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime start = OffsetDateTime.now(TimeZoneConfig.getZoneId()).truncatedTo(ChronoUnit.MINUTES);

	@Column(name = "endtime", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime end;

	@Column(name = "paused_at", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime pausedAt;

	@Type(PostgreSQLIntervalType.class)
	@Column(name = "break_duration", columnDefinition = "interval")
	private Duration breakDuration = Duration.ZERO;

	@Type(PostgreSQLIntervalType.class)
	@Column(name = "duration", columnDefinition = "interval", insertable = false, updatable = false)
	@Generated(event = { EventType.INSERT, EventType.UPDATE })
	private @Nullable Duration duration;

	@Type(PostgreSQLIntervalType.class)
	@Column(name = "net_duration", columnDefinition = "interval", insertable = false, updatable = false)
	@Generated(event = { EventType.INSERT, EventType.UPDATE })
	private @Nullable Duration netDuration;

	@Column(name = "focus_rating")
	private @Nullable Integer focusRating;

	@Column(name = "comment", columnDefinition = "TEXT")
	private @Nullable String comment;

	@Column(name = "outcome_summary", columnDefinition = "TEXT")
	private @Nullable String outcomeSummary;

	public Session() {
	}

	public Session(@Nullable UUID id, String status, OffsetDateTime start, @Nullable OffsetDateTime end, Duration breakDuration,
			@Nullable Duration duration, @Nullable Duration netDuration, @Nullable Integer focusRating, @Nullable String comment, @Nullable String outcomeSummary) {
		this.id = id;
		this.status = status;
		this.start = start;
		this.end = end;
		this.breakDuration = breakDuration;
		this.duration = duration;
		this.netDuration = netDuration;
		this.focusRating = focusRating;
		this.comment = comment;
		this.outcomeSummary = outcomeSummary;
	}

	@PrePersist
	public void prePersist() {
		if (this.id == null) {
			this.id = UUID.ofEpochMillis(System.currentTimeMillis());
		}
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public OffsetDateTime getStart() {
		return start;
	}

	public void setStart(OffsetDateTime start) {
		this.start = start;
	}

	public @Nullable OffsetDateTime getEnd() {
		return end;
	}

	public void setEnd(@Nullable OffsetDateTime end) {
		this.end = end;
	}

	public @Nullable OffsetDateTime getPausedAt() {
		return pausedAt;
	}

	public void setPausedAt(@Nullable OffsetDateTime pausedAt) {
		this.pausedAt = pausedAt;
	}

	public boolean isPaused() {
		return this.pausedAt != null && this.end == null;
	}

	public Duration getBreakDuration() {
		return breakDuration;
	}

	public void setBreakDuration(Duration breakDuration) {
		this.breakDuration = breakDuration;
	}

	public @Nullable Duration getDuration() {
		return duration;
	}

	public void setDuration(@Nullable Duration duration) {
		this.duration = duration;
	}

	public @Nullable Duration getNetDuration() {
		return netDuration;
	}

	public void setNetDuration(@Nullable Duration netDuration) {
		this.netDuration = netDuration;
	}

	public @Nullable Integer getFocusRating() {
		return focusRating;
	}

	public void setFocusRating(@Nullable Integer focusRating) {
		this.focusRating = focusRating;
	}

	public @Nullable String getComment() {
		return comment;
	}

	public void setComment(@Nullable String comment) {
		this.comment = comment;
	}

	public @Nullable String getOutcomeSummary() {
		return outcomeSummary;
	}

	public void setOutcomeSummary(@Nullable String outcomeSummary) {
		this.outcomeSummary = outcomeSummary;
	}

	public boolean isInProgress() {
		return "IN_PROGRESS".equalsIgnoreCase(this.status) || "PAUSED".equalsIgnoreCase(this.status) || this.end == null;
	}

	public void stop(@Nullable OffsetDateTime stopTime, @Nullable Duration breakDuration, @Nullable Integer focusRating, @Nullable String outcomeSummary, @Nullable String comment) {
		OffsetDateTime effectiveStop = stopTime != null ? stopTime : OffsetDateTime.now(TimeZoneConfig.getZoneId()).truncatedTo(ChronoUnit.MINUTES);
		if (breakDuration != null) {
			this.breakDuration = breakDuration;
		} else if (this.pausedAt != null && effectiveStop.isAfter(this.pausedAt)) {
			Duration existing = this.breakDuration != null ? this.breakDuration : Duration.ZERO;
			this.breakDuration = existing.plus(Duration.between(this.pausedAt, effectiveStop));
		}
		this.pausedAt = null;
		this.end = effectiveStop;
		this.status = "COMPLETED";
		if (focusRating != null && focusRating > 0) {
			this.focusRating = focusRating;
		}
		if (outcomeSummary != null && !outcomeSummary.isBlank()) {
			this.outcomeSummary = outcomeSummary;
		}
		if (comment != null && !comment.isBlank()) {
			this.comment = comment;
		}
	}

	@Override
	public String toString() {
		return String.format(
				"Session [id=%s, status=%s, start=%s, end=%s, breakDuration=%s, duration=%s, netDuration=%s, focusRating=%s, comment=%s, outcomeSummary=%s]",
				id, status, start, end, breakDuration, duration, netDuration, focusRating, comment, outcomeSummary);
	}
}
