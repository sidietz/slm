package de.oberamsystems.slm.model;

public enum LabResultCategory {
	BLOOD_PANEL("Blood Panel"),
	VITAMINS_MINERALS("Vitamins & Minerals"),
	HORMONES_THYROID("Hormones & Thyroid"),
	METABOLIC_LIPIDS("Metabolic & Lipids"),
	LIVER_KIDNEY("Liver & Kidney"),
	INFLAMMATION("Inflammation"),
	DRUG_LEVEL("Drug Level (TDM)"),
	URINE_OTHER("Urine & Other");

	private final String displayName;

	LabResultCategory(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
