package de.oberamsystems.slm.model;

public enum GiftOccasion {
	CHRISTMAS("Christmas", "bi-snow", "bg-danger-subtle text-danger"),
	BIRTHDAY("Birthday", "bi-cake2-fill", "bg-warning-subtle text-warning-emphasis"),
	ANNIVERSARY("Anniversary", "bi-heart-fill", "bg-danger-subtle text-danger"),
	WEDDING("Wedding", "bi-gem", "bg-info-subtle text-info-emphasis"),
	VALENTINES_DAY("Valentine's Day", "bi-hearts", "bg-danger-subtle text-danger"),
	MOTHERS_DAY("Mother's Day", "bi-flower1", "bg-pink-subtle text-danger"),
	FATHERS_DAY("Father's Day", "bi-award-fill", "bg-primary-subtle text-primary"),
	EASTER("Easter", "bi-egg-fill", "bg-success-subtle text-success"),
	GRADUATION("Graduation", "bi-mortarboard-fill", "bg-primary-subtle text-primary"),
	HOUSEWARMING("Housewarming", "bi-house-heart-fill", "bg-success-subtle text-success"),
	THANK_YOU("Thank You", "bi-emoji-smile-fill", "bg-info-subtle text-info-emphasis"),
	JUST_BECAUSE("Just Because", "bi-stars", "bg-secondary-subtle text-secondary"),
	OTHER("Other", "bi-gift", "bg-light text-dark border");

	private final String displayName;
	private final String iconClass;
	private final String badgeClass;

	GiftOccasion(String displayName, String iconClass, String badgeClass) {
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
}
