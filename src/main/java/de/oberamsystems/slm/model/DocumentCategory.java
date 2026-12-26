package de.oberamsystems.slm.model;

public enum DocumentCategory {
	WARRANTY("Warranty", "bi-shield-check", "bg-info-subtle text-info-emphasis"),
	INSURANCE("Insurance", "bi-umbrella", "bg-primary-subtle text-primary"),
	UNIVERSITY_CERTIFICATE("University / Certificate", "bi-mortarboard", "bg-indigo-subtle text-primary"),
	VEHICLE_PAPER("Vehicle / TÜV", "bi-car-front", "bg-warning-subtle text-warning-emphasis"),
	MEDICAL_LAB("Medical & Lab Report", "bi-heart-pulse", "bg-danger-subtle text-danger"),
	ID_PASSPORT("ID & Passport", "bi-person-vcard", "bg-dark-subtle text-dark"),
	CONTRACT_DOC("Contract", "bi-file-earmark-text", "bg-secondary-subtle text-secondary"),
	RECEIPT_INVOICE("Receipt / Invoice", "bi-receipt", "bg-success-subtle text-success"),
	TAX_RECORD("Tax Record", "bi-percent", "bg-danger-subtle text-danger"),
	OTHER("Other", "bi-file-earmark", "bg-light text-dark border");

	private final String displayName;
	private final String icon;
	private final String badgeClass;

	DocumentCategory(String displayName, String icon, String badgeClass) {
		this.displayName = displayName;
		this.icon = icon;
		this.badgeClass = badgeClass;
	}

	public String getDisplayName() {
		return displayName;
	}

	public String getIcon() {
		return icon;
	}

	public String getBadgeClass() {
		return badgeClass;
	}
}
