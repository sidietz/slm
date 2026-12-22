package de.oberamsystems.slm.model;

public enum PensionInsuranceType {
	GRV("Gesetzliche RV (GRV)"),
	MINIJOB_OPT_OUT("Minijob RV-Befreiung"),
	NONE("Exempt / None");

	private final String displayName;

	PensionInsuranceType(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
