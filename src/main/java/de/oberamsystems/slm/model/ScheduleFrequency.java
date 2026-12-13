package de.oberamsystems.slm.model;

import java.time.LocalDate;

public enum ScheduleFrequency {
	DAILY("Daily"),
	WEEKLY("Weekly"),
	BIWEEKLY("Bi-Weekly"),
	MONTHLY("Monthly"),
	QUARTERLY("Quarterly"),
	YEARLY("Yearly");

	private final String displayName;

	ScheduleFrequency(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}

	public LocalDate advance(LocalDate date) {
		return switch (this) {
			case DAILY -> date.plusDays(1);
			case WEEKLY -> date.plusWeeks(1);
			case BIWEEKLY -> date.plusWeeks(2);
			case MONTHLY -> date.plusMonths(1);
			case QUARTERLY -> date.plusMonths(3);
			case YEARLY -> date.plusYears(1);
		};
	}
}
