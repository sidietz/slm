package de.oberamsystems.slm.model;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.Type;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.annotations.UuidGenerator.Style;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.hibernate.generator.EventType;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;

import io.hypersistence.utils.hibernate.type.interval.PostgreSQLIntervalType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "romantic_date")
public class RomanticDate {

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@ManyToOne(fetch = FetchType.EAGER)
	@JoinColumn(name = "human_id", nullable = false)
	private @Nullable Human human;

	@Column(name = "title", nullable = false, columnDefinition = "TEXT")
	private String title = "";

	@Column(name = "date_number")
	private @Nullable Integer dateNumber;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "category", nullable = false, columnDefinition = "date_category")
	private DateCategory category = DateCategory.OTHER;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "status", nullable = false, columnDefinition = "date_status")
	private DateStatus status = DateStatus.PLANNED;

	@Column(name = "starttime", nullable = false, columnDefinition = "TIMESTAMPTZ")
	@DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
	private @Nullable OffsetDateTime start;

	@Column(name = "endtime", columnDefinition = "TIMESTAMPTZ")
	@DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
	private @Nullable OffsetDateTime end;

	@Type(PostgreSQLIntervalType.class)
	@Column(name = "duration", columnDefinition = "interval", insertable = false, updatable = false)
	@Generated(event = { EventType.INSERT, EventType.UPDATE })
	private @Nullable Duration duration;

	@Column(name = "location", columnDefinition = "TEXT")
	private @Nullable String location;

	@ManyToOne(fetch = FetchType.EAGER)
	@JoinColumn(name = "point_id")
	private @Nullable Point point;

	@Column(name = "cost", precision = 10, scale = 2)
	private @Nullable BigDecimal cost;

	@Column(name = "significance")
	private @Nullable Integer significance;

	@Column(name = "rating")
	private @Nullable Integer rating;

	@Column(name = "highlights", columnDefinition = "TEXT")
	private @Nullable String highlights;

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	@Column(name = "created_at", columnDefinition = "TIMESTAMPTZ", insertable = false, updatable = false)
	private @Nullable OffsetDateTime createdAt;

	public RomanticDate() {
	}

	public RomanticDate(Human human, String title, DateCategory category, OffsetDateTime start) {
		this.human = human;
		this.title = title;
		this.category = category;
		this.start = start;
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public @Nullable Human getHuman() {
		return human;
	}

	public void setHuman(@Nullable Human human) {
		this.human = human;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public @Nullable Integer getDateNumber() {
		return dateNumber;
	}

	public void setDateNumber(@Nullable Integer dateNumber) {
		this.dateNumber = dateNumber;
	}

	public DateCategory getCategory() {
		return category;
	}

	public void setCategory(DateCategory category) {
		this.category = category != null ? category : DateCategory.OTHER;
	}

	public DateStatus getStatus() {
		return status;
	}

	public void setStatus(DateStatus status) {
		this.status = status != null ? status : DateStatus.PLANNED;
	}

	public @Nullable OffsetDateTime getStart() {
		return start;
	}

	public void setStart(@Nullable OffsetDateTime start) {
		this.start = start;
	}

	public @Nullable OffsetDateTime getEnd() {
		return end;
	}

	public void setEnd(@Nullable OffsetDateTime end) {
		this.end = end;
	}

	public @Nullable Duration getDuration() {
		return duration;
	}

	public void setDuration(@Nullable Duration duration) {
		this.duration = duration;
	}

	public @Nullable String getLocation() {
		return location;
	}

	public void setLocation(@Nullable String location) {
		this.location = location;
	}

	public @Nullable Point getPoint() {
		return point;
	}

	public void setPoint(@Nullable Point point) {
		this.point = point;
	}

	public @Nullable BigDecimal getCost() {
		return cost;
	}

	public void setCost(@Nullable BigDecimal cost) {
		this.cost = cost;
	}

	public @Nullable Integer getSignificance() {
		return significance;
	}

	public void setSignificance(@Nullable Integer significance) {
		this.significance = significance;
	}

	public @Nullable Integer getRating() {
		return rating;
	}

	public void setRating(@Nullable Integer rating) {
		this.rating = rating;
	}

	public @Nullable String getHighlights() {
		return highlights;
	}

	public void setHighlights(@Nullable String highlights) {
		this.highlights = highlights;
	}

	public @Nullable String getNotes() {
		return notes;
	}

	public void setNotes(@Nullable String notes) {
		this.notes = notes;
	}

	public @Nullable OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(@Nullable OffsetDateTime createdAt) {
		this.createdAt = createdAt;
	}
}
