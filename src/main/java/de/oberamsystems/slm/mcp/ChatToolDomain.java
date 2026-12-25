package de.oberamsystems.slm.mcp;

import java.util.Locale;

import org.jspecify.annotations.Nullable;

public enum ChatToolDomain {
	ALL("All Tools"),
	CALENDAR_TASKS("Calendar & Tasks"),
	FINANCE_TAX("Finance & Tax"),
	SESSIONS_WELLNESS("Sessions & Wellness"),
	PEOPLE_MOBILITY("People & Mobility");

	private final String displayName;

	ChatToolDomain(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}

	public static ChatToolDomain fromString(@Nullable String raw) {
		if (raw == null || raw.isBlank()) {
			return ALL;
		}
		try {
			return ChatToolDomain.valueOf(raw.trim().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException ex) {
			return ALL;
		}
	}
}
