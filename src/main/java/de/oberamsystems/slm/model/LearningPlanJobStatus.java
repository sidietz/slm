package de.oberamsystems.slm.model;

public enum LearningPlanJobStatus {
	QUEUED("Queued", "bg-warning-subtle text-warning-emphasis", "bi-hourglass-split"),
	RUNNING("Generating", "bg-primary-subtle text-primary", "bi-cpu-fill"),
	COMPLETED("Completed", "bg-success-subtle text-success", "bi-check-circle-fill"),
	FAILED("Failed", "bg-danger-subtle text-danger", "bi-exclamation-triangle-fill"),
	CANCELLED("Cancelled", "bg-secondary-subtle text-secondary", "bi-slash-circle");

	private final String displayName;
	private final String badgeCssClass;
	private final String bootstrapIcon;

	LearningPlanJobStatus(String displayName, String badgeCssClass, String bootstrapIcon) {
		this.displayName = displayName;
		this.badgeCssClass = badgeCssClass;
		this.bootstrapIcon = bootstrapIcon;
	}

	public String getDisplayName() {
		return displayName;
	}

	public String getBadgeCssClass() {
		return badgeCssClass;
	}

	public String getBootstrapIcon() {
		return bootstrapIcon;
	}

	public boolean isActive() {
		return this == QUEUED || this == RUNNING;
	}

	public boolean isTerminal() {
		return !isActive();
	}
}
