package de.oberamsystems.slm.model;

public enum ReconcileState {
	NEW("N", "New"),
	CLEARED("C", "Cleared"),
	RECONCILED("R", "Reconciled");

	private final String code;
	private final String displayName;

	ReconcileState(String code, String displayName) {
		this.code = code;
		this.displayName = displayName;
	}

	public String getCode() {
		return code;
	}

	public String getDisplayName() {
		return displayName;
	}
}
