package de.oberamsystems.slm.model;

public enum EmploymentType {
	REGULAR("Regular Employment"),
	WERKSTUDENT("Werkstudent (Werkstudentenprivileg)"),
	MINIJOB("Minijob"),
	MIDIJOB("Midijob (Übergangsbereich)");

	private final String displayName;

	EmploymentType(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
