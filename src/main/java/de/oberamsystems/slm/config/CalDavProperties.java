package de.oberamsystems.slm.config;

import java.util.Locale;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "slm.caldav")
public class CalDavProperties {

	private boolean enabled = false;

	private String baseUrl = "";

	private String username = "";

	private String password = "";

	private long syncIntervalMs = 900_000L;

	private boolean calendarReadOnly = true;

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public String getBaseUrl() {
		return baseUrl;
	}

	public void setBaseUrl(String baseUrl) {
		this.baseUrl = baseUrl != null ? baseUrl.trim() : "";
	}

	public String getUsername() {
		return username;
	}

	public void setUsername(String username) {
		this.username = username != null ? username.trim() : "";
	}

	public String getPassword() {
		return password;
	}

	public void setPassword(String password) {
		this.password = password != null ? password : "";
	}

	public long getSyncIntervalMs() {
		return syncIntervalMs;
	}

	public void setSyncIntervalMs(long syncIntervalMs) {
		this.syncIntervalMs = syncIntervalMs;
	}

	public boolean isCalendarReadOnly() {
		return calendarReadOnly;
	}

	public void setCalendarReadOnly(boolean calendarReadOnly) {
		this.calendarReadOnly = calendarReadOnly;
	}

	public boolean isConfigured() {
		return enabled && !baseUrl.isBlank() && !username.isBlank() && !password.isBlank();
	}

	public boolean isCalendarWritable() {
		return isConfigured() && !calendarReadOnly;
	}

	/**
	 * Normalizes the Nextcloud CalDAV calendar home URL for fallback discovery:
	 * <ul>
	 *   <li>{@code https://host/nextcloud/remote.php/dav/calendars/user/} → kept as-is</li>
	 *   <li>{@code https://host/nextcloud/remote.php/dav} → appends {@code /calendars/<username>/}</li>
	 *   <li>{@code https://host} or {@code https://host/nextcloud} → appends {@code /remote.php/dav/calendars/<username>/}</li>
	 * </ul>
	 */
	public String resolveCalendarHomeUrl() {
		String trimmed = baseUrl.trim();
		if (trimmed.isEmpty()) {
			return "";
		}
		String noTrailing = trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
		String lower = noTrailing.toLowerCase(java.util.Locale.ROOT);
		if (lower.contains("/calendars/")) {
			return noTrailing + "/";
		}
		if (lower.endsWith("/remote.php/dav")) {
			return noTrailing + "/calendars/" + username + "/";
		}
		if (lower.contains("/remote.php/dav/")) {
			return noTrailing + "/";
		}
		return noTrailing + "/remote.php/dav/calendars/" + username + "/";
	}

	public boolean isDirectCalendarHomeUrl() {
		return baseUrl.trim().toLowerCase(java.util.Locale.ROOT).contains("/calendars/");
	}
}
