package de.oberamsystems.slm.model;

import java.time.LocalDate;
import java.time.OffsetDateTime;

import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;

import jakarta.persistence.*;

@Entity
public class LearningItem {
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	private String title;
	private @Nullable String description;
	private @Nullable String author;
	@Enumerated(EnumType.STRING)
	@JdbcType(value = PostgreSQLEnumJdbcType.class)
	private @Nullable SourceEnum source;
	@Enumerated(EnumType.STRING)
	@JdbcType(value = PostgreSQLEnumJdbcType.class)
	private @Nullable StatusEnum status;
	private @Nullable Float progress;
	@Column(name = "start_date", columnDefinition = "DATE")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate start;
	@Column(name = "end_date", columnDefinition = "DATE")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate end;
	@Column(name = "last_updated", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime lastUpdated;
	
	public LearningItem() {
	}

	public LearningItem(@Nullable Long id, String title, @Nullable String description, @Nullable String author, @Nullable SourceEnum source, @Nullable StatusEnum status,
			@Nullable Float progress, @Nullable LocalDate start, @Nullable LocalDate end, @Nullable OffsetDateTime lastUpdated) {
		super();
		this.id = id;
		this.title = title;
		this.description = description;
		this.author = author;
		this.source = source;
		this.status = status;
		this.progress = progress;
		this.start = start;
		this.end = end;
		this.lastUpdated = lastUpdated;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public @Nullable String getDescription() {
		return description;
	}

	public void setDescription(@Nullable String description) {
		this.description = description;
	}

	public @Nullable String getAuthor() {
		return author;
	}

	public void setAuthor(@Nullable String author) {
		this.author = author;
	}

	public @Nullable SourceEnum getSource() {
		return source;
	}

	public void setSource(@Nullable SourceEnum source) {
		this.source = source;
	}

	public @Nullable StatusEnum getStatus() {
		return status;
	}

	public void setStatus(@Nullable StatusEnum status) {
		this.status = status;
	}

	public @Nullable Float getProgress() {
		return progress;
	}

	public void setProgress(@Nullable Float progress) {
		this.progress = progress;
	}

	public @Nullable LocalDate getStart() {
		return start;
	}

	public void setStart(@Nullable LocalDate start) {
		this.start = start;
	}

	public @Nullable LocalDate getEnd() {
		return end;
	}

	public void setEnd(@Nullable LocalDate end) {
		this.end = end;
	}

	public @Nullable OffsetDateTime getLastUpdated() {
		return lastUpdated;
	}

	public void setLastUpdated(@Nullable OffsetDateTime lastUpdated) {
		this.lastUpdated = lastUpdated;
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}

	@Override
	public String toString() {
		return String.format("LearningItem [id=%s, title=%s, author=%s, source=%s, status=%s, progress=%s]",
				id, title, author, source, status, progress);
	}
}
