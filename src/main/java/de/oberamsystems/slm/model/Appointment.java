package de.oberamsystems.slm.model;

import java.time.Duration;
import java.time.OffsetDateTime;

import org.jspecify.annotations.Nullable;

import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Type;
import org.hibernate.generator.EventType;

import io.hypersistence.utils.hibernate.type.interval.PostgreSQLIntervalType;
import jakarta.persistence.*;

@Entity
public class Appointment {
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	@ManyToOne
	@JoinColumn(name = "doctor_id", referencedColumnName = "id")
	private Doctor doctor;
	@Column(name = "departure", columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime departure;
	@Column(name = "arrival", columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime arrival;
	@Type(PostgreSQLIntervalType.class)
	@Column(name = "travel_duration", columnDefinition = "interval", insertable = false, updatable = false)
	@Generated(event = { EventType.INSERT, EventType.UPDATE })
	private @Nullable Duration travelDuration;
	@Column(name = "starttime", columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime start;
	@Column(name = "endtime", columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime end;
	@Type(PostgreSQLIntervalType.class)
	@Column(name = "duration", columnDefinition = "interval", insertable = false, updatable = false)
	@Generated(event = { EventType.INSERT, EventType.UPDATE })
	private @Nullable Duration duration;
	@Column(name = "arrival_home", columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime arrivalHome;
	@Type(PostgreSQLIntervalType.class)
	@Column(name = "complete_duration", columnDefinition = "interval", insertable = false, updatable = false)
	@Generated(event = { EventType.INSERT, EventType.UPDATE })
	private @Nullable Duration completeDuration;
	private @Nullable String comment;
	
	public Appointment() {
	}
	
	public Appointment(@Nullable Long id, Doctor doctor, OffsetDateTime departure, OffsetDateTime arrival, @Nullable Duration travelDuration,
			OffsetDateTime start, OffsetDateTime end, @Nullable Duration duration, OffsetDateTime arrivalHome,
			@Nullable Duration completeDuration, @Nullable String comment) {
		super();
		this.id = id;
		this.doctor = doctor;
		this.departure = departure;
		this.arrival = arrival;
		this.travelDuration = travelDuration;
		this.start = start;
		this.end = end;
		this.duration = duration;
		this.arrivalHome = arrivalHome;
		this.completeDuration = completeDuration;
		this.comment = comment;
	}

	public Doctor getDoctor() {
		return doctor;
	}

	public void setDoctor(Doctor doctor) {
		this.doctor = doctor;
	}

	public OffsetDateTime getDeparture() {
		return departure;
	}

	public void setDeparture(OffsetDateTime departure) {
		this.departure = departure;
	}

	public OffsetDateTime getArrival() {
		return arrival;
	}

	public void setArrival(OffsetDateTime arrival) {
		this.arrival = arrival;
	}

	public @Nullable Duration getTravelDuration() {
		return travelDuration;
	}

	public void setTravelDuration(@Nullable Duration travelDuration) {
		this.travelDuration = travelDuration;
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

	public OffsetDateTime getArrivalHome() {
		return arrivalHome;
	}

	public void setArrivalHome(OffsetDateTime arrivalHome) {
		this.arrivalHome = arrivalHome;
	}

	public @Nullable Duration getCompleteDuration() {
		return completeDuration;
	}

	public void setCompleteDuration(@Nullable Duration completeDuration) {
		this.completeDuration = completeDuration;
	}

	public @Nullable String getComment() {
		return comment;
	}

	public void setComment(@Nullable String comment) {
		this.comment = comment;
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}
}
