package de.oberamsystems.slm.model;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;

import jakarta.persistence.*;

@Entity
public class Press {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	private String name;
	private String hq;
	@Column(name = "founding_date", columnDefinition = "DATE")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate foundingDate;
	
	@OneToMany
	private Set<Book> books = new HashSet<Book>();

	public Press() {
	}

	public Press(@Nullable Long id, String name, String hq, @Nullable LocalDate foundingDate, Set<Book> books) {
		super();
		this.id = id;
		this.name = name;
		this.hq = hq;
		this.foundingDate = foundingDate;
		this.books = books;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getHq() {
		return hq;
	}

	public void setHq(String hq) {
		this.hq = hq;
	}

	public @Nullable LocalDate getFoundingDate() {
		return foundingDate;
	}

	public void setFoundingDate(@Nullable LocalDate foundingDate) {
		this.foundingDate = foundingDate;
	}

	public Set<Book> getBooks() {
		return books;
	}

	public void setBooks(Set<Book> books) {
		this.books = books;
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}
}
