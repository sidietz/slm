package de.oberamsystems.slm.model;

public enum PayType {
	HOURLY("Hourly Wage"),
	MONTHLY_FIXED("Fixed Monthly Gross");

	private final String displayName;

	PayType(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
