package de.oberamsystems.slm.model;

public enum TaxFilingStatus {
	SINGLE("Einzelveranlagung (Single)"),
	MARRIED_JOINT("Zusammenveranlagung (Splittingtarif)");

	private final String displayName;

	TaxFilingStatus(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
