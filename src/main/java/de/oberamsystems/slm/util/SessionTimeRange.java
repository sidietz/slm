package de.oberamsystems.slm.util;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;

import org.jspecify.annotations.Nullable;

public enum SessionTimeRange {
	WTD("Week to Date", "bi-calendar-week"),
	LAST_WEEK("Last Week", "bi-calendar-minus"),
	MTD("Month to Date", "bi-calendar-month"),
	LAST_MONTH("Last Month", "bi-calendar2-month"),
	YEAR("Year", "bi-calendar-range"),
	TOTAL("Total", "bi-infinity");

	private static final DateTimeFormatter LABEL_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy");

	private final String displayName;
	private final String iconClass;

	SessionTimeRange(String displayName, String iconClass) {
		this.displayName = displayName;
		this.iconClass = iconClass;
	}

	public String getDisplayName() {
		return displayName;
	}

	public String getIconClass() {
		return iconClass;
	}

	public static SessionTimeRange fromParam(@Nullable String param) {
		if (param == null || param.isBlank()) {
			return TOTAL;
		}
		String normalized = param.trim().toUpperCase(Locale.ROOT);
		if ("MONTH".equals(normalized)) {
			return LAST_MONTH;
		}
		if ("YTD".equals(normalized)) {
			return YEAR;
		}
		try {
			return SessionTimeRange.valueOf(normalized);
		} catch (IllegalArgumentException e) {
			return TOTAL;
		}
	}

	public @Nullable OffsetDateTime getStartInclusive(ZonedDateTime now) {
		LocalDate today = now.toLocalDate();
		return switch (this) {
			case WTD -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case LAST_WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1)
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case MTD -> today.withDayOfMonth(1)
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case LAST_MONTH -> today.withDayOfMonth(1).minusMonths(1)
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case YEAR -> today.withDayOfYear(1)
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case TOTAL -> null;
		};
	}

	public @Nullable OffsetDateTime getEndExclusive(ZonedDateTime now) {
		LocalDate today = now.toLocalDate();
		return switch (this) {
			case WTD, MTD, YEAR -> today.plusDays(1)
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case LAST_WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case LAST_MONTH -> today.withDayOfMonth(1)
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case TOTAL -> null;
		};
	}

	public boolean matches(@Nullable OffsetDateTime timestamp, ZonedDateTime now) {
		if (this == TOTAL) {
			return true;
		}
		if (timestamp == null) {
			return false;
		}
		@Nullable OffsetDateTime from = getStartInclusive(now);
		@Nullable OffsetDateTime to = getEndExclusive(now);
		boolean afterOrEqFrom = (from == null) || !timestamp.isBefore(from);
		boolean beforeTo = (to == null) || timestamp.isBefore(to);
		return afterOrEqFrom && beforeTo;
	}

	public String formatWindow(ZonedDateTime now) {
		if (this == TOTAL) {
			return "All Time";
		}
		@Nullable OffsetDateTime from = getStartInclusive(now);
		@Nullable OffsetDateTime to = getEndExclusive(now);
		if (from == null || to == null) {
			return "All Time";
		}
		LocalDate startDate = from.atZoneSameInstant(now.getZone()).toLocalDate();
		LocalDate endDateInclusive = to.atZoneSameInstant(now.getZone()).toLocalDate().minusDays(1);
		if (startDate.equals(endDateInclusive)) {
			return LABEL_FMT.format(startDate);
		}
		return LABEL_FMT.format(startDate) + " – " + LABEL_FMT.format(endDateInclusive);
	}
}
