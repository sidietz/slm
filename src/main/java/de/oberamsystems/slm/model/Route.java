package de.oberamsystems.slm.model;

import org.jspecify.annotations.Nullable;

import jakarta.persistence.*;

@Entity
@Table(name = "route")
public class Route {
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	private String name;
	private @Nullable String description;
	@ManyToOne
	@JoinColumn(name="start_point", referencedColumnName="id")
	private Point start;
	@JoinColumn(name="end_point", referencedColumnName="id")
	@ManyToOne
	private Point end;
	private @Nullable Double airDistance;
	private @Nullable Double driveDistance;
	
	public Route() {
	}

	public Route(@Nullable Long id, String name, @Nullable String description, Point start, Point end, @Nullable Double airDistance,
			@Nullable Double driveDistance) {
		super();
		this.id = id;
		this.name = name;
		this.description = description;
		this.start = start;
		this.end = end;
		this.airDistance = airDistance;
		this.driveDistance = driveDistance;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public @Nullable String getDescription() {
		return description;
	}

	public void setDescription(@Nullable String description) {
		this.description = description;
	}

	public Point getStart() {
		return start;
	}

	public void setStart(Point start) {
		this.start = start;
	}

	public Point getEnd() {
		return end;
	}

	public void setEnd(Point end) {
		this.end = end;
	}

	public @Nullable Double getAirDistance() {
		return airDistance;
	}

	public void setAirDistance(@Nullable Double airDistance) {
		this.airDistance = airDistance;
	}

	public @Nullable Double getDriveDistance() {
		return driveDistance;
	}

	public void setDriveDistance(@Nullable Double driveDistance) {
		this.driveDistance = driveDistance;
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}
}
