package de.oberamsystems.slm.model;

import java.time.LocalDate;

import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;

import jakarta.persistence.*;

@Entity
public class Manufacturer {
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	private String name;
	private @Nullable String hq;
	@Column(name = "founding_date", columnDefinition = "DATE")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate foundingDate;

	public Manufacturer() {
	}

	public Manufacturer(@Nullable Long id, String name, @Nullable String hq, @Nullable LocalDate foundingDate) {
		super();
		this.id = id;
		this.name = name;
		this.hq = hq;
		this.foundingDate = foundingDate;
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

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}
}
