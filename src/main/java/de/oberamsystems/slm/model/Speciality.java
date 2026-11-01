package de.oberamsystems.slm.model;

import org.jspecify.annotations.Nullable;

import jakarta.persistence.*;

@Entity
public class Speciality {
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	private String title;
	
	public Speciality() {
	}

	public Speciality(@Nullable Long id, String title) {
		super();
		this.id = id;
		this.title = title;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}

	@Override
	public String toString() {
		return String.format("Speciality [id=%s, title=%s]", id, title);
	}
	
}
