package de.oberamsystems.slm.model;

import java.time.LocalDate;

import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;

import jakarta.persistence.*;

@Entity
public class Game {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	private String title;
	private @Nullable String series;
	@ManyToOne
	@JoinColumn(name = "publisher_id", referencedColumnName = "id")
	private @Nullable Publisher publisher;
	@ManyToOne
	@JoinColumn(name = "studio_id", referencedColumnName = "id")
	private @Nullable Studio studio;
	private float price;
	@Column(name = "release_date", columnDefinition = "DATE")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate releaseDate;
	@Column(name = "last_played", columnDefinition = "DATE")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate lastPlayed;

	public Game() {
	}

	public Game(@Nullable Long id, String title, @Nullable String series, @Nullable Studio studio, @Nullable Publisher publisher, float price,
			@Nullable LocalDate releaseDate, @Nullable LocalDate lastPlayed) {
		super();
		this.id = id;
		this.title = title;
		this.series = series;
		this.studio = studio;
		this.publisher = publisher;
		this.price = price;
		this.releaseDate = releaseDate;
		this.lastPlayed = lastPlayed;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public @Nullable String getSeries() {
		return series;
	}

	public void setSeries(@Nullable String series) {
		this.series = series;
	}

	public @Nullable Studio getStudio() {
		return studio;
	}

	public void setStudio(@Nullable Studio studio) {
		this.studio = studio;
	}

	public @Nullable Publisher getPublisher() {
		return publisher;
	}

	public void setPublisher(@Nullable Publisher publisher) {
		this.publisher = publisher;
	}

	public float getPrice() {
		return price;
	}

	public void setPrice(float price) {
		this.price = price;
	}

	public @Nullable LocalDate getReleaseDate() {
		return releaseDate;
	}

	public void setReleaseDate(@Nullable LocalDate releaseDate) {
		this.releaseDate = releaseDate;
	}

	public @Nullable LocalDate getLastPlayed() {
		return lastPlayed;
	}

	public void setLastPlayed(@Nullable LocalDate lastPlayed) {
		this.lastPlayed = lastPlayed;
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}
}
