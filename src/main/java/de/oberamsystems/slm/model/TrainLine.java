package de.oberamsystems.slm.model;

import java.util.HashSet;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import jakarta.persistence.*;

@Entity
@Table(name = "trainline")
public class TrainLine {
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	private String name;
	private @Nullable String description;
	@ManyToMany
	@JoinTable(name = "line_station", joinColumns = @JoinColumn(name = "line_id"), inverseJoinColumns = @JoinColumn(name = "station_id"))
	private Set<TrainStation2> stations = new HashSet<>();
	
	public TrainLine() {
	}

	public TrainLine(@Nullable Long id, String name, @Nullable String description, Set<TrainStation2> stations) {
		super();
		this.id = id;
		this.name = name;
		this.description = description;
		this.stations = stations;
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

	public Set<TrainStation2> getStations() {
		return stations;
	}

	public void setStations(Set<TrainStation2> stations) {
		this.stations = stations;
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}
}
