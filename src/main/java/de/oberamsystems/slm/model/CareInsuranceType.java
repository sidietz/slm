package de.oberamsystems.slm.model;

public enum CareInsuranceType {
	GPV("Gesetzliche PV (GPV)"),
	PPV("Private PV (PPV)"),
	NONE("Exempt / None");

	private final String displayName;

	CareInsuranceType(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
