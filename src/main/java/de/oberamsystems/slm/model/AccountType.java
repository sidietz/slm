package de.oberamsystems.slm.model;

public enum AccountType {
	ASSET("Asset", "bg-primary-subtle text-primary", true),
	BANK("Bank", "bg-info-subtle text-info-emphasis", true),
	CASH("Cash", "bg-success-subtle text-success-emphasis", true),
	CREDIT("Credit Card", "bg-danger-subtle text-danger-emphasis", false),
	LIABILITY("Liability", "bg-warning-subtle text-warning-emphasis", false),
	INCOME("Income", "bg-success-subtle text-success", false),
	EXPENSE("Expense", "bg-secondary-subtle text-secondary-emphasis", true),
	EQUITY("Equity", "bg-dark-subtle text-dark", false);

	private final String displayName;
	private final String badgeClass;
	private final boolean debitNormal;

	AccountType(String displayName, String badgeClass, boolean debitNormal) {
		this.displayName = displayName;
		this.badgeClass = badgeClass;
		this.debitNormal = debitNormal;
	}

	public String getDisplayName() {
		return displayName;
	}

	public String getBadgeClass() {
		return badgeClass;
	}

	public boolean isDebitNormal() {
		return debitNormal;
	}

	public boolean isAssetCategory() {
		return this == ASSET || this == BANK || this == CASH;
	}

	public boolean isLiabilityCategory() {
		return this == LIABILITY || this == CREDIT;
	}
}
