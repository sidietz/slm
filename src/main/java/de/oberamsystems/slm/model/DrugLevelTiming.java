package de.oberamsystems.slm.model;

public enum DrugLevelTiming {
	NOT_APPLICABLE("N/A"),
	TROUGH("Trough (Talspiegel)"),
	PEAK("Peak (Spitzenspiegel)"),
	RANDOM("Random"),
	STEADY_STATE("Steady State");

	private final String displayName;

	DrugLevelTiming(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
