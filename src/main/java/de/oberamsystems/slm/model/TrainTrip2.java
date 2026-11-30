package de.oberamsystems.slm.model;

import jakarta.persistence.*;

import java.time.Duration;
import java.time.OffsetDateTime;

import org.hibernate.annotations.Type;
import org.jspecify.annotations.Nullable;

import io.hypersistence.utils.hibernate.type.interval.PostgreSQLIntervalType;

@Entity
public class TrainTrip2 {
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	
	@ManyToOne
	private TrainLine line;

	@ManyToOne
	private TrainStation2 origin;
	@ManyToOne
	private TrainStation2 destination;
	
	@Column(name = "starttime", columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime start;
	@Column(name = "endtime", columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime end;
	@Type(PostgreSQLIntervalType.class)
	@Column(name = "duration", columnDefinition = "interval", insertable = false, updatable = false)
	@org.hibernate.annotations.Generated(event = { org.hibernate.generator.EventType.INSERT, org.hibernate.generator.EventType.UPDATE })
	private @Nullable Duration duration;
	
	public TrainTrip2() {
	}
	
	public TrainTrip2(@Nullable Long id, TrainLine line, TrainStation2 origin, TrainStation2 destination, OffsetDateTime start, OffsetDateTime end,
			@Nullable Duration duration) {
		this.id = id;
		this.line = line;
		this.origin = origin;
		this.destination = destination;
		this.start = start;
		this.end = end;
		this.duration = duration;
	}

	public TrainLine getLine() {
		return line;
	}

	public void setLine(TrainLine line) {
		this.line = line;
	}

	public TrainStation2 getOrigin() {
		return origin;
	}

	public void setOrigin(TrainStation2 origin) {
		this.origin = origin;
	}

	public TrainStation2 getDestination() {
		return destination;
	}

	public void setDestination(TrainStation2 destination) {
		this.destination = destination;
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
