package de.oberamsystems.slm.model;

public enum MedicationCategory {
	PRESCRIPTION("Prescription"),
	OTC("OTC"),
	SUPPLEMENT("Supplement");

	private final String displayName;

	MedicationCategory(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
