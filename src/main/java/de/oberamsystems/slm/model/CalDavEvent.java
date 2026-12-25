package de.oberamsystems.slm.model;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;
import org.jspecify.annotations.Nullable;

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

@Entity
@Table(name = "caldav_event")
public class CalDavEvent {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private @Nullable UUID id;

	@ManyToOne(fetch = FetchType.EAGER)
	@JoinColumn(name = "calendar_id", nullable = false)
	private CalDavCalendar calendar;

	@Column(name = "uid", nullable = false, columnDefinition = "TEXT")
	private String uid = "";

	@Column(name = "href", nullable = false, columnDefinition = "TEXT")
	private String href = "";

	@Column(name = "etag", columnDefinition = "TEXT")
	private @Nullable String etag;

	@Column(name = "summary", nullable = false, columnDefinition = "TEXT")
	private String summary = "";

	@Column(name = "description", columnDefinition = "TEXT")
	private @Nullable String description;

	@Column(name = "location", columnDefinition = "TEXT")
	private @Nullable String location;

	@Column(name = "start_time", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime startTime = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	@Column(name = "end_time", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime endTime = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	@Column(name = "all_day", nullable = false)
	private boolean allDay = false;

	@Column(name = "rrule", columnDefinition = "TEXT")
	private @Nullable String rrule;

	@Column(name = "status", columnDefinition = "TEXT")
	private @Nullable String status;

	@Column(name = "categories", columnDefinition = "TEXT")
	private @Nullable String categories;

	@Column(name = "raw_ical", columnDefinition = "TEXT")
	private @Nullable String rawIcal;

	@Column(name = "updated_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime updatedAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	public CalDavEvent() {
	}

	@PrePersist
	@PreUpdate
	public void touch() {
		updatedAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public CalDavCalendar getCalendar() {
		return calendar;
	}

	public void setCalendar(CalDavCalendar calendar) {
		this.calendar = calendar;
	}

	public String getUid() {
		return uid;
	}

	public void setUid(String uid) {
		this.uid = uid;
	}

	public String getHref() {
		return href;
	}

	public void setHref(String href) {
		this.href = href;
	}

	public @Nullable String getEtag() {
		return etag;
	}

	public void setEtag(@Nullable String etag) {
		this.etag = etag;
	}

	public String getSummary() {
		return summary;
	}

	public void setSummary(String summary) {
		this.summary = summary;
	}

	public @Nullable String getDescription() {
		return description;
	}

	public void setDescription(@Nullable String description) {
		this.description = description;
	}

	public @Nullable String getLocation() {
		return location;
	}

	public void setLocation(@Nullable String location) {
		this.location = location;
	}

	public OffsetDateTime getStartTime() {
		return startTime;
	}

	public void setStartTime(OffsetDateTime startTime) {
		this.startTime = startTime;
	}

	public OffsetDateTime getEndTime() {
		return endTime;
	}

	public void setEndTime(OffsetDateTime endTime) {
		this.endTime = endTime;
	}

	public boolean isAllDay() {
		return allDay;
	}

	public void setAllDay(boolean allDay) {
		this.allDay = allDay;
	}

	public @Nullable String getRrule() {
		return rrule;
	}

	public void setRrule(@Nullable String rrule) {
		this.rrule = rrule;
	}

	public @Nullable String getStatus() {
		return status;
	}

	public void setStatus(@Nullable String status) {
		this.status = status;
	}

	public @Nullable String getCategories() {
		return categories;
	}

	public void setCategories(@Nullable String categories) {
		this.categories = categories;
	}

	public @Nullable String getRawIcal() {
		return rawIcal;
	}

	public void setRawIcal(@Nullable String rawIcal) {
		this.rawIcal = rawIcal;
	}

	public OffsetDateTime getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(OffsetDateTime updatedAt) {
		this.updatedAt = updatedAt;
	}
}
