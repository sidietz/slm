package de.oberamsystems.slm.model;

import java.time.Duration;
import java.time.OffsetDateTime;

import org.hibernate.annotations.Type;
import org.jspecify.annotations.Nullable;

import io.hypersistence.utils.hibernate.type.interval.PostgreSQLIntervalType;
import jakarta.persistence.*;

@Entity
public class Activity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	@ManyToOne
	@JoinColumn(name = "type", referencedColumnName = "id")
	private ActivityType type;
	private String title;
	private @Nullable String location;
	@Column(name = "starttime", columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime start;
	@Column(name = "endtime", columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime end;
	@Type(PostgreSQLIntervalType.class)
	@Column(name = "duration", columnDefinition = "interval", insertable = false, updatable = false)
	@org.hibernate.annotations.Generated(event = { org.hibernate.generator.EventType.INSERT, org.hibernate.generator.EventType.UPDATE })
	private @Nullable Duration duration;

	public Activity() {
	}

	public Activity(@Nullable Long id, ActivityType type, String title, @Nullable String location, OffsetDateTime start, OffsetDateTime end, @Nullable Duration duration) {
		this.id = id;
		this.type = type;
		this.title = title;
		this.location = location;
		this.start = start;
		this.end = end;
		this.duration = duration;
	}

	public ActivityType getType() {
		return type;
	}

	public void setType(ActivityType type) {
		this.type = type;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public @Nullable String getLocation() {
		return location;
	}

	public void setLocation(@Nullable String location) {
		this.location = location;
	}

	public OffsetDateTime getStart() {
		return start;
	}

	public void setStart(OffsetDateTime start) {
		this.start = start;
	}

	public OffsetDateTime getEnd() {
		return end;
	}

	public void setEnd(OffsetDateTime end) {
		this.end = end;
	}

	public @Nullable Duration getDuration() {
		return duration;
	}

	public void setDuration(@Nullable Duration duration) {
		this.duration = duration;
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}
}
