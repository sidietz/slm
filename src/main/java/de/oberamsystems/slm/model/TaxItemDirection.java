package de.oberamsystems.slm.model;

public enum TaxItemDirection {
	INCOME("Income"),
	EXPENSE("Expense");

	private final String displayName;

	TaxItemDirection(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
