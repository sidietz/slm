package de.oberamsystems.slm.model;

public enum TaxAnlageCode {
	N("Anlage N (Nichtselbständige Arbeit)"),
	SONDERAUSGABEN("Anlage Sonderausgaben"),
	VORSORGEAUFWAND("Anlage Vorsorgeaufwand"),
	KAP("Anlage KAP (Kapitalerträge)"),
	KIND("Anlage Kind"),
	R("Anlage R (Renten)"),
	V("Anlage V (Vermietung & Verpachtung)"),
	AV("Anlage AV (Riester-Altersvorsorge)"),
	UNTERHALT("Anlage Unterhalt (§ 33a EStG)"),
	AGB("Anlage Außergewöhnliche Belastungen (§ 33 EStG)"),
	UNASSIGNED("Unassigned");

	private final String displayName;

	TaxAnlageCode(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
