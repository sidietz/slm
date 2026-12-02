package de.oberamsystems.slm.model;

public enum GiftDirection {
	GIVEN("Given / To Give", "bi-gift-fill", "bg-primary-subtle text-primary"),
	RECEIVED("Received", "bi-box2-heart-fill", "bg-success-subtle text-success");

	private final String displayName;
	private final String iconClass;
	private final String badgeClass;

	GiftDirection(String displayName, String iconClass, String badgeClass) {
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
