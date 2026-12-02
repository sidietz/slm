package de.oberamsystems.slm.model;

import org.jspecify.annotations.Nullable;

public enum GiftStatus {
	IDEA("Idea", "bi-lightbulb", "bg-secondary-subtle text-secondary"),
	PLANNED("Planned", "bi-calendar-check", "bg-info-subtle text-info-emphasis"),
	ORDERED("Ordered", "bi-truck", "bg-warning-subtle text-warning-emphasis"),
	BOUGHT("Bought", "bi-bag-check-fill", "bg-primary-subtle text-primary"),
	WRAPPED("Wrapped", "bi-box-seam-fill", "bg-primary text-white"),
	GIVEN("Given", "bi-check-circle-fill", "bg-success-subtle text-success"),
	RECEIVED("Received", "bi-box2-heart-fill", "bg-success-subtle text-success"),
	CANCELLED("Cancelled", "bi-x-circle", "bg-dark-subtle text-dark");

	private final String displayName;
	private final String iconClass;
	private final String badgeClass;

	GiftStatus(String displayName, String iconClass, String badgeClass) {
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

	public @Nullable GiftStatus nextStatus() {
		return switch (this) {
			case IDEA -> PLANNED;
			case PLANNED -> ORDERED;
			case ORDERED -> BOUGHT;
			case BOUGHT -> WRAPPED;
			case WRAPPED -> GIVEN;
			case GIVEN, RECEIVED, CANCELLED -> null;
		};
	}
}
