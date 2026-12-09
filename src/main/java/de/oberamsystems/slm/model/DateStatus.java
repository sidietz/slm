package de.oberamsystems.slm.model;

import org.jspecify.annotations.Nullable;

public enum DateStatus {
	IDEA("Idea", "bi-lightbulb", "bg-secondary-subtle text-secondary"),
	PLANNED("Planned", "bi-calendar-heart", "bg-primary-subtle text-primary"),
	COMPLETED("Completed", "bi-check-circle-fill", "bg-success-subtle text-success"),
	CANCELLED("Cancelled", "bi-x-circle", "bg-dark-subtle text-dark");

	private final String displayName;
	private final String iconClass;
	private final String badgeClass;

	DateStatus(String displayName, String iconClass, String badgeClass) {
		this.displayName = displayName;
		this.iconClass = iconClass;
		this.badgeClass = badgeClass;
	}

	public String getDisplayName() {
		return displayName;
	}

	public String getIconClass() {
		return iconClass;
	}

	public String getBadgeClass() {
		return badgeClass;
	}

	public @Nullable DateStatus nextStatus() {
		return switch (this) {
			case IDEA -> PLANNED;
			case PLANNED -> COMPLETED;
			case COMPLETED, CANCELLED -> null;
		};
	}
}
