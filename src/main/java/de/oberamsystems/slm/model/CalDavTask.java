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
@Table(name = "caldav_task")
public class CalDavTask {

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

	@Column(name = "status", nullable = false, columnDefinition = "TEXT")
	private String status = "NEEDS-ACTION";

	@Column(name = "priority", nullable = false)
	private short priority = 0;

	@Column(name = "percent_complete", nullable = false)
	private short percentComplete = 0;

	@Column(name = "due_date", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime dueDate;

	@Column(name = "start_date", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime startDate;

	@Column(name = "completed_at", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime completedAt;

	@Column(name = "categories", columnDefinition = "TEXT")
	private @Nullable String categories;

	@Column(name = "parent_uid", columnDefinition = "TEXT")
	private @Nullable String parentUid;

	@Column(name = "raw_ical", columnDefinition = "TEXT")
	private @Nullable String rawIcal;

	@Column(name = "updated_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime updatedAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	public CalDavTask() {
	}

	@PrePersist
	@PreUpdate
	public void touch() {
		updatedAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());
	}

	public boolean isCompleted() {
		return "COMPLETED".equalsIgnoreCase(status);
	}

	public boolean isOverdue() {
		return !isCompleted() && !"CANCELLED".equalsIgnoreCase(status)
				&& dueDate != null && dueDate.isBefore(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
	}

	public String getPriorityLabel() {
		if (priority >= 1 && priority <= 4) {
			return "High";
		}
		if (priority == 5) {
			return "Medium";
		}
		if (priority >= 6 && priority <= 9) {
			return "Low";
		}
		return "None";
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

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public short getPriority() {
		return priority;
	}

	public void setPriority(short priority) {
		this.priority = priority;
	}

	public short getPercentComplete() {
		return percentComplete;
	}

	public void setPercentComplete(short percentComplete) {
		this.percentComplete = percentComplete;
	}

	public @Nullable OffsetDateTime getDueDate() {
		return dueDate;
	}

	public void setDueDate(@Nullable OffsetDateTime dueDate) {
		this.dueDate = dueDate;
	}

	public @Nullable OffsetDateTime getStartDate() {
		return startDate;
	}

	public void setStartDate(@Nullable OffsetDateTime startDate) {
		this.startDate = startDate;
	}

	public @Nullable OffsetDateTime getCompletedAt() {
		return completedAt;
	}

	public void setCompletedAt(@Nullable OffsetDateTime completedAt) {
		this.completedAt = completedAt;
	}

	public @Nullable String getCategories() {
		return categories;
	}

	public void setCategories(@Nullable String categories) {
		this.categories = categories;
	}

	public @Nullable String getParentUid() {
		return parentUid;
	}

	public void setParentUid(@Nullable String parentUid) {
		this.parentUid = parentUid;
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
