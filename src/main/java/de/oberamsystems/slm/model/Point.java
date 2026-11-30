package de.oberamsystems.slm.model;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import jakarta.persistence.*;

@Entity
@Table(name = "point")
public class Point {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	private String name;
	private @Nullable String description;
	private @Nullable Double latitude;
	private @Nullable Double longitude;
	private Boolean isHome = false;
	@OneToMany(mappedBy="start")
	private List<Route> starts = new ArrayList<Route>();
	@OneToMany(mappedBy="end")
	private List<Route> ends = new ArrayList<Route>();
	@OneToMany(mappedBy="point")
	private List<Doctor> doctors = new ArrayList<Doctor>();

	public Point() {
	}

	public Point(@Nullable Long id, String name, @Nullable String description, @Nullable Double latitude, @Nullable Double longitude) {
		this.id = id;
		this.name = name;
		this.description = description;
		this.latitude = latitude;
		this.longitude = longitude;
		this.isHome = false;
	}

	public Point(@Nullable Long id, String name, @Nullable String description, @Nullable Double latitude, @Nullable Double longitude, Boolean isHome) {
		this.id = id;
		this.name = name;
		this.description = description;
		this.latitude = latitude;
		this.longitude = longitude;
		this.isHome = isHome;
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

	public @Nullable Double getLatitude() {
		return latitude;
	}

	public void setLatitude(@Nullable Double latitude) {
		this.latitude = latitude;
	}

	public @Nullable Double getLongitude() {
		return longitude;
	}

	public void setLongitude(@Nullable Double longitude) {
		this.longitude = longitude;
	}

	public List<Route> getStarts() {
		return starts;
	}

	public void setStarts(List<Route> starts) {
		this.starts = starts;
	}

	public List<Route> getEnds() {
		return ends;
	}

	public void setEnds(List<Route> ends) {
		this.ends = ends;
	}

	public Boolean getIsHome() {
		return isHome;
	}

	public void setIsHome(Boolean isHome) {
		this.isHome = isHome;
	}

	public List<Doctor> getDoctors() {
		return doctors;
	}

	public void setDoctors(List<Doctor> doctors) {
		this.doctors = doctors;
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}
}
