package de.oberamsystems.slm.model;

import jakarta.persistence.*;

import java.time.Duration;
import java.time.OffsetDateTime;

import org.jspecify.annotations.Nullable;

import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Type;
import org.hibernate.generator.EventType;

import io.hypersistence.utils.hibernate.type.interval.PostgreSQLIntervalType;

@Entity
public class CarTrip {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;

	@ManyToOne
	@JoinColumn(name = "car_id", referencedColumnName = "id")
	private Car car;

	@ManyToOne
	@JoinColumn(name = "start_point_id", referencedColumnName = "id")
	private Point startPoint;

	@ManyToOne
	@JoinColumn(name = "end_point_id", referencedColumnName = "id")
	private Point endPoint;

	@Column(name = "distance", insertable = false, updatable = false)
	@Generated(event = { EventType.INSERT, EventType.UPDATE })
	private @Nullable Double distance;

	@Column(name = "starttime", columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime start;

	@Column(name = "endtime", columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime end;

	@Type(PostgreSQLIntervalType.class)
	@Column(name = "duration", columnDefinition = "interval", insertable = false, updatable = false)
	@Generated(event = { EventType.INSERT, EventType.UPDATE })
	private @Nullable Duration duration;

	public CarTrip() {
	}

	public CarTrip(@Nullable Long id, Car car, Point startPoint, Point endPoint, OffsetDateTime start,
			OffsetDateTime end, @Nullable Duration duration) {
		super();
		this.id = id;
		this.car = car;
		this.startPoint = startPoint;
		this.endPoint = endPoint;
		this.start = start;
		this.end = end;
		this.duration = duration;
	}

	public Car getCar() {
		return car;
	}

	public void setCar(Car car) {
		this.car = car;
	}

	public Point getStartPoint() {
		return startPoint;
	}

	public void setStartPoint(Point startPoint) {
		this.startPoint = startPoint;
	}

	public Point getEndPoint() {
		return endPoint;
	}

	public void setEndPoint(Point endPoint) {
		this.endPoint = endPoint;
	}

	public @Nullable Double getDistance() {
		return distance;
	}

	public void setDistance(@Nullable Double distance) {
		this.distance = distance;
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
