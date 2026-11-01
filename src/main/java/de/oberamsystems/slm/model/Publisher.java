package de.oberamsystems.slm.model;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;

import jakarta.persistence.*;

@Entity
public class Publisher {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	private String name;
	private @Nullable String hq;
	@Column(name = "founding_date", columnDefinition = "DATE")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate foundingDate;
	
	@OneToMany
	private Set<Game> games = new HashSet<Game>();

	public Publisher() {
	}

	public Publisher(@Nullable Long id, String name, @Nullable String hq, @Nullable LocalDate foundingDate, Set<Game> games) {
		super();
		this.id = id;
		this.name = name;
		this.hq = hq;
		this.foundingDate = foundingDate;
		this.games = games;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public @Nullable String getHq() {
		return hq;
	}

	public void setHq(@Nullable String hq) {
		this.hq = hq;
	}

	public @Nullable LocalDate getFoundingDate() {
		return foundingDate;
	}

	public void setFoundingDate(@Nullable LocalDate foundingDate) {
		this.foundingDate = foundingDate;
	}

	public Set<Game> getGames() {
		return games;
	}

	public void setGames(Set<Game> games) {
		this.games = games;
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}
}
