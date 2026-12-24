package de.oberamsystems.slm.util;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.jspecify.annotations.Nullable;

public enum SalaryTimeRange {
	THIS_MONTH("This Month", "bi-calendar-month"),
	LAST_MONTH("Last Month", "bi-calendar2-month"),
	THIS_QUARTER("This Quarter", "bi-calendar3-range"),
	LAST_QUARTER("Last Quarter", "bi-calendar2-range"),
	THIS_YEAR("This Year", "bi-calendar-date"),
	LAST_YEAR("Last Year", "bi-calendar2-date"),
	TOTAL("Total", "bi-infinity");

	private static final DateTimeFormatter LABEL_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy");

	private final String displayName;
	private final String iconClass;

	SalaryTimeRange(String displayName, String iconClass) {
		this.displayName = displayName;
		this.iconClass = iconClass;
	}

	public String getDisplayName() {
		return displayName;
	}

	public String getIconClass() {
		return iconClass;
	}

	public static SalaryTimeRange fromParam(@Nullable String param) {
		if (param == null || param.isBlank()) {
			return THIS_MONTH;
		}
		String normalized = param.trim().toUpperCase(Locale.ROOT);
		if ("MTD".equals(normalized) || "MONTH".equals(normalized)) {
			return THIS_MONTH;
		}
		if ("QTD".equals(normalized) || "QUARTER".equals(normalized)) {
			return THIS_QUARTER;
		}
		if ("YTD".equals(normalized) || "YEAR".equals(normalized)) {
			return THIS_YEAR;
		}
		try {
			return SalaryTimeRange.valueOf(normalized);
		} catch (IllegalArgumentException e) {
			return THIS_MONTH;
		}
	}

	public @Nullable OffsetDateTime getStartInclusive(ZonedDateTime now) {
		LocalDate today = now.toLocalDate();
		int currentQuarterStartMonth = ((today.getMonthValue() - 1) / 3) * 3 + 1;
		LocalDate thisQuarterStart = LocalDate.of(today.getYear(), currentQuarterStartMonth, 1);

		return switch (this) {
			case THIS_MONTH -> today.withDayOfMonth(1)
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case LAST_MONTH -> today.withDayOfMonth(1).minusMonths(1)
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case THIS_QUARTER -> thisQuarterStart
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case LAST_QUARTER -> thisQuarterStart.minusMonths(3)
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case THIS_YEAR -> today.withDayOfYear(1)
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case LAST_YEAR -> LocalDate.of(today.getYear() - 1, 1, 1)
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case TOTAL -> null;
		};
	}

	public @Nullable OffsetDateTime getEndExclusive(ZonedDateTime now) {
		LocalDate today = now.toLocalDate();
		int currentQuarterStartMonth = ((today.getMonthValue() - 1) / 3) * 3 + 1;
		LocalDate thisQuarterStart = LocalDate.of(today.getYear(), currentQuarterStartMonth, 1);

		return switch (this) {
			case THIS_MONTH, THIS_QUARTER, THIS_YEAR -> today.plusDays(1)
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case LAST_MONTH -> today.withDayOfMonth(1)
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case LAST_QUARTER -> thisQuarterStart
					.atStartOfDay(now.getZone()).toOffsetDateTime();
			case LAST_YEAR -> LocalDate.of(today.getYear(), 1, 1)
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
