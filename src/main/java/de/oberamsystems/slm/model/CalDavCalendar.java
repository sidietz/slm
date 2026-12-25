package de.oberamsystems.slm.model;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;
import org.jspecify.annotations.Nullable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "caldav_calendar")
public class CalDavCalendar {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private @Nullable UUID id;

	@Column(name = "href", nullable = false, unique = true, columnDefinition = "TEXT")
	private String href = "";

	@Column(name = "display_name", nullable = false, columnDefinition = "TEXT")
	private String displayName = "";

	@Column(name = "color", columnDefinition = "TEXT")
	private @Nullable String color;

	@Column(name = "ctag", columnDefinition = "TEXT")
	private @Nullable String ctag;

	@Column(name = "supports_events", nullable = false)
	private boolean supportsEvents = true;

	@Column(name = "supports_tasks", nullable = false)
	private boolean supportsTasks = false;

	@Column(name = "enabled", nullable = false)
	private boolean enabled = true;

	@Column(name = "last_synced_at", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime lastSyncedAt;

	@Column(name = "last_sync_error", columnDefinition = "TEXT")
	private @Nullable String lastSyncError;

	public CalDavCalendar() {
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public String getHref() {
		return href;
	}

	public void setHref(String href) {
		this.href = href;
	}

	public String getDisplayName() {
		return displayName;
	}

	public void setDisplayName(String displayName) {
		this.displayName = displayName;
	}

	public @Nullable String getColor() {
		return color;
	}

	public void setColor(@Nullable String color) {
		this.color = color;
	}

	public String getEffectiveColor() {
		return (color != null && !color.isBlank()) ? color : "#3b82f6";
	}

	public @Nullable String getCtag() {
		return ctag;
	}

	public void setCtag(@Nullable String ctag) {
		this.ctag = ctag;
	}

	public boolean isSupportsEvents() {
		return supportsEvents;
	}

	public void setSupportsEvents(boolean supportsEvents) {
		this.supportsEvents = supportsEvents;
	}

	public boolean isSupportsTasks() {
		return supportsTasks;
	}

	public void setSupportsTasks(boolean supportsTasks) {
		this.supportsTasks = supportsTasks;
	}

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public @Nullable OffsetDateTime getLastSyncedAt() {
		return lastSyncedAt;
	}

	public void setLastSyncedAt(@Nullable OffsetDateTime lastSyncedAt) {
		this.lastSyncedAt = lastSyncedAt;
	}

	public @Nullable String getLastSyncError() {
		return lastSyncError;
	}

	public void setLastSyncError(@Nullable String lastSyncError) {
		this.lastSyncError = lastSyncError;
	}
}
