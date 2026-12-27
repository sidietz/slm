package de.oberamsystems.slm.model;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

import org.jspecify.annotations.Nullable;

import de.oberamsystems.slm.config.TimeZoneConfig;

public class LastDoneHabitEntry {
	
	private @Nullable Long id;
	private @Nullable OffsetDateTime date;
	private @Nullable String difference;
	
	public LastDoneHabitEntry() {
	}

	public LastDoneHabitEntry(@Nullable Long id, @Nullable Object date, @Nullable String difference) {
		super();
		this.id = id;
		this.date = switch (date) {
			case Instant instant -> instant.atZone(TimeZoneConfig.getZoneId()).toOffsetDateTime();
			case OffsetDateTime odt -> odt.atZoneSameInstant(TimeZoneConfig.getZoneId()).toOffsetDateTime();
			case LocalDateTime ldt -> ldt.atZone(TimeZoneConfig.getZoneId()).toOffsetDateTime();
			case java.sql.Timestamp ts -> ts.toInstant().atZone(TimeZoneConfig.getZoneId()).toOffsetDateTime();
			case null, default -> null;
		};
		this.difference = difference;
	}

	public @Nullable OffsetDateTime getDate() {
		return date;
	}

	public void setDate(@Nullable OffsetDateTime date) {
		this.date = date;
	}

	public @Nullable String getDifference() {
		return difference;
	}

	public void setDifference(@Nullable String difference) {
		this.difference = difference;
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}
}
