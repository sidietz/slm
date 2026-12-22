package de.oberamsystems.slm.model;

public enum SpecialPaymentType {
	WEIHNACHTSGELD("Weihnachtsgeld"),
	URLAUBSGELD("Urlaubsgeld"),
	BONUS("Bonus / Prämie"),
	OVERTIME_PAYOUT("Overtime Payout (Überstundenauszahlung)"),
	OTHER("Other Special Payment (Sonderzahlung)");

	private final String displayName;

	SpecialPaymentType(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
