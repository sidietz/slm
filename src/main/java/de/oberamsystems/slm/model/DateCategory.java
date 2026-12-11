package de.oberamsystems.slm.model;

public enum DateCategory {
	ACTIVITY("Activity / Adventure", "bi-compass-fill", "bg-primary-subtle text-primary"),
	CINEMA("Cinema", "bi-film", "bg-dark-subtle text-dark"),
	CLUB("Club / Nightlife", "bi-music-note-beamed", "bg-danger-subtle text-danger"),
	COFFEE("Coffee / Café", "bi-cup-hot-fill", "bg-warning-subtle text-warning-emphasis"),
	CONCERT("Concert", "bi-boombox-fill", "bg-danger-subtle text-danger"),
	COOKING_AT_HOME("Cooking / Night In", "bi-house-heart-fill", "bg-success-subtle text-success"),
	DINNER("Dinner / Restaurant", "bi-utensils", "bg-danger-subtle text-danger"),
	DRINKS("Drinks / Bar", "bi-cup-straw", "bg-warning-subtle text-warning-emphasis"),
	FESTIVAL("Festival", "bi-stars", "bg-warning-subtle text-warning-emphasis"),
	KARAOKE("Karaoke", "bi-mic-fill", "bg-danger-subtle text-danger"),
	LAKE("Lake / Beach", "bi-water", "bg-info-subtle text-info-emphasis"),
	MUSEUM("Museum / Exhibition", "bi-bank2", "bg-secondary-subtle text-secondary"),
	NETFLIX("Netflix / Movie Night", "bi-tv-fill", "bg-dark-subtle text-dark"),
	PICNIC("Picnic", "bi-basket2-fill", "bg-success-subtle text-success"),
	SAUNA("Sauna", "bi-thermometer-sun", "bg-warning-subtle text-warning-emphasis"),
	SHOPPING("Shopping", "bi-bag-heart-fill", "bg-primary-subtle text-primary"),
	SWIMMING_POOL("Swimming Pool", "bi-droplet-fill", "bg-info-subtle text-info-emphasis"),
	VACATION("Vacation", "bi-airplane-fill", "bg-primary-subtle text-primary"),
	WALK("Walk / Outdoors", "bi-tree-fill", "bg-success-subtle text-success"),
	WEEKEND_TRIP("Day / Weekend Trip", "bi-luggage-fill", "bg-primary-subtle text-primary"),
	WELLNESS("Wellness / Spa", "bi-flower1", "bg-info-subtle text-info-emphasis"),
	ZOO("Zoo / Wildlife Park", "bi-binoculars-fill", "bg-success-subtle text-success"),
	OTHER("Other", "bi-heart", "bg-light text-dark border");

	private final String displayName;
	private final String iconClass;
	private final String badgeClass;

	DateCategory(String displayName, String iconClass, String badgeClass) {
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
