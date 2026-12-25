package de.oberamsystems.slm.model;

public enum LearningTopicStatus {
	TODO("To Do", "bg-secondary-subtle text-secondary", "bi-circle"),
	IN_PROGRESS("In Progress", "bg-primary-subtle text-primary", "bi-play-circle-fill"),
	REVIEW("Review", "bg-warning-subtle text-warning-emphasis", "bi-arrow-repeat"),
	MASTERED("Mastered", "bg-success-subtle text-success", "bi-check-circle-fill");

	private final String displayName;
	private final String badgeCssClass;
	private final String bootstrapIcon;

	LearningTopicStatus(String displayName, String badgeCssClass, String bootstrapIcon) {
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

	public LearningTopicStatus next() {
		return switch (this) {
			case TODO -> IN_PROGRESS;
			case IN_PROGRESS -> REVIEW;
			case REVIEW -> MASTERED;
			case MASTERED -> TODO;
		};
	}
}
