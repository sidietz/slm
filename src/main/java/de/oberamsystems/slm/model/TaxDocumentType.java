package de.oberamsystems.slm.model;

public enum TaxDocumentType {
	INVOICE("Invoice / Rechnung"),
	PAYSLIP_MONTHLY("Monthly Payslip (Brutto-Netto)"),
	LOHNSTEUERBESCHEINIGUNG("Elektronische Lohnsteuerbescheinigung"),
	DONATION_RECEIPT("Donation Receipt (Zuwendungsbestätigung)"),
	INSURANCE_CERTIFICATE("Insurance Certificate (Beitragsbescheinigung)"),
	BANK_TAX_CERTIFICATE("Bank Tax Certificate (Steuerbescheinigung KAP)"),
	RENTAL_STATEMENT("Rental / Nebenkosten Statement"),
	OTHER("Other Tax Document");

	private final String displayName;

	TaxDocumentType(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
