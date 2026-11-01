package de.oberamsystems.slm.model;

import java.util.List;

import org.jspecify.annotations.Nullable;

import jakarta.persistence.*;

@Entity
public class Habit {
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	private String name;
	private @Nullable String description;
	@OneToMany(mappedBy="habit")
	private @Nullable List<HabitEntry> entries;
	
	public Habit() {
	}

	public Habit(@Nullable Long id, String name) {
		this.id = id;
		this.name = name;
	}

	public Habit(@Nullable Long id, String name, @Nullable String description, @Nullable List<HabitEntry> entries) {
		this.id = id;
		this.name = name;
		this.description = description;
		this.entries = entries;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}

	public @Nullable String getDescription() {
		return description;
	}

	public void setDescription(@Nullable String description) {
		this.description = description;
	}

	public @Nullable List<HabitEntry> getEntries() {
		return entries;
	}

	public void setEntries(@Nullable List<HabitEntry> entries) {
		this.entries = entries;
	}
}
