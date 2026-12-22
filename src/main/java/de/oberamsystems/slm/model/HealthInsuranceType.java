package de.oberamsystems.slm.model;

public enum HealthInsuranceType {
	GKV("Gesetzliche KV (GKV)"),
	PKV("Private KV (PKV)"),
	NONE("Exempt / None");

	private final String displayName;

	HealthInsuranceType(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
