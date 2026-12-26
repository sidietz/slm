package de.oberamsystems.slm.model;

public enum ReceiptDraftStatus {
	QUEUED("Queued", "bg-warning-subtle text-warning-emphasis"),
	RUNNING("Extracting", "bg-primary-subtle text-primary"),
	NEEDS_REVIEW("Needs Review", "bg-info-subtle text-info-emphasis"),
	BOOKED("Booked", "bg-success-subtle text-success"),
	DISCARDED("Discarded", "bg-secondary-subtle text-secondary"),
	FAILED("Failed", "bg-danger-subtle text-danger");

	private final String displayName;
	private final String badgeClass;

	ReceiptDraftStatus(String displayName, String badgeClass) {
		this.displayName = displayName;
		this.badgeClass = badgeClass;
	}

	public String getDisplayName() { return displayName; }
	public String getBadgeClass() { return badgeClass; }
}
