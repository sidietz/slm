package de.oberamsystems.slm.model;

public enum LabResultFlag {
	LOW("Low", "bg-info-subtle text-info-emphasis"),
	NORMAL("Normal", "bg-success-subtle text-success"),
	HIGH("High", "bg-warning-subtle text-warning-emphasis"),
	CRITICAL_LOW("Critical Low", "bg-danger text-white"),
	CRITICAL_HIGH("Critical High", "bg-danger text-white"),
	SUBTHERAPEUTIC("Subtherapeutic", "bg-warning-subtle text-warning-emphasis"),
	THERAPEUTIC("Therapeutic", "bg-success-subtle text-success"),
	SUPRATHERAPEUTIC("Supratherapeutic", "bg-danger text-white"),
	UNKNOWN("Unknown", "bg-secondary-subtle text-secondary");

	private final String displayName;
	private final String badgeClass;

	LabResultFlag(String displayName, String badgeClass) {
		this.displayName = displayName;
		this.badgeClass = badgeClass;
	}

	public String getDisplayName() {
		return displayName;
	}

	public String getBadgeClass() {
		return badgeClass;
	}
}
