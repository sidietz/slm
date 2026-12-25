package de.oberamsystems.slm.mcp;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.converter.StringToOffsetDateTimeConverter;
import de.oberamsystems.slm.model.CalDavCalendar;
import de.oberamsystems.slm.model.CalDavCalendarRepository;
import de.oberamsystems.slm.model.CalDavTask;
import de.oberamsystems.slm.model.CalendarEvent;
import de.oberamsystems.slm.model.CalendarEventRepository;
import de.oberamsystems.slm.service.CalDavSyncService;
import de.oberamsystems.slm.service.CalDavSyncService.CalendarEventView;
import de.oberamsystems.slm.service.CalDavSyncService.SyncSummary;

@Service
public class McpCalendarTools {

	@Autowired
	private CalendarEventRepository calendarEventRepo;

	@Autowired
	private CalDavCalendarRepository calDavCalendarRepo;

	@Autowired
	private CalDavSyncService calDavSyncService;

	@Tool(description = "Retrieve calendar events ordered by start time descending, optionally restricted to upcoming events within the next N days")
	public List<Map<String, Object>> getCalendarEvents(
			@ToolParam(description = "Optional: if set, return only upcoming events within the next N days", required = false) @Nullable Integer upcomingDays,
			@ToolParam(description = "Maximum number of events to return (default 20)", required = false) @Nullable Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 20;
		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		OffsetDateTime cutoff = (upcomingDays != null && upcomingDays > 0) ? now.plusDays(upcomingDays) : null;

		return calendarEventRepo.findAll(Sort.by(Sort.Direction.DESC, "start")).stream()
				.filter(e -> cutoff == null || (e.getStart() != null && !e.getStart().isBefore(now) && !e.getStart().isAfter(cutoff)))
				.limit(max)
				.map(e -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", e.getId());
					m.put("title", e.getTitle());
					m.put("description", e.getDescription());
					m.put("start", e.getStart() != null ? e.getStart().toString() : null);
					m.put("end", e.getEnd() != null ? e.getEnd().toString() : null);
					m.put("durationMinutes", e.getDuration() != null ? e.getDuration().toMinutes() : null);
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Create a new calendar event with title, start time, end time, and optional description")
	public Map<String, Object> createCalendarEvent(
			@ToolParam(description = "Event title") String title,
			@ToolParam(description = "Start time in format YYYY-MM-DDTHH:mm") String startStr,
			@ToolParam(description = "End time in format YYYY-MM-DDTHH:mm") String endStr,
			@ToolParam(description = "Optional event description or details", required = false) @Nullable String description) {

		OffsetDateTime start = StringToOffsetDateTimeConverter.parse(startStr);
		OffsetDateTime end = StringToOffsetDateTimeConverter.parse(endStr);
		if (start == null || end == null) {
			throw new IllegalArgumentException("Invalid start or end datetime: " + startStr + ", " + endStr);
		}

		CalendarEvent event = new CalendarEvent(null, title.trim(), description, start, end);
		event = calendarEventRepo.save(event);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", event.getId());
		res.put("title", event.getTitle());
		res.put("start", event.getStart().toString());
		res.put("end", event.getEnd().toString());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "List all discovered Nextcloud CalDAV calendars and task lists sorted alphabetically by displayName")
	public List<Map<String, Object>> listCalDavCalendars() {
		return calDavCalendarRepo.findAllByOrderByDisplayNameAsc().stream()
				.map(c -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", String.valueOf(c.getId()));
					m.put("displayName", c.getDisplayName());
					m.put("href", c.getHref());
					m.put("color", c.getEffectiveColor());
					m.put("supportsEvents", c.isSupportsEvents());
					m.put("supportsTasks", c.isSupportsTasks());
					m.put("enabled", c.isEnabled());
					m.put("lastSyncedAt", c.getLastSyncedAt() != null ? c.getLastSyncedAt().toString() : null);
					m.put("lastSyncError", c.getLastSyncError());
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Retrieve upcoming Nextcloud CalDAV events (with recurring RRULE expansion) sorted chronologically ascending")
	public List<Map<String, Object>> getNextcloudEvents(
			@ToolParam(description = "Number of days ahead to include (default 14)", required = false) @Nullable Integer daysAhead,
			@ToolParam(description = "Optional calendar display name (matched case-insensitively)", required = false) @Nullable String calendarName,
			@ToolParam(description = "Maximum number of events to return (default 50)", required = false) @Nullable Integer limit) {

		int days = (daysAhead != null && daysAhead > 0) ? daysAhead : 14;
		int max = (limit != null && limit > 0) ? limit : 50;
		UUID calId = resolveCalendarIdByName(calendarName);

		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		List<CalendarEventView> events = calDavSyncService.getExpandedEvents(now, now.plusDays(days), calId);
		return events.stream()
				.limit(max)
				.map(ev -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("eventId", ev.eventId().toString());
					m.put("calendarName", ev.calendarName());
					m.put("summary", ev.summary());
					m.put("description", ev.description());
					m.put("location", ev.location());
					m.put("start", ev.startTime().toString());
					m.put("end", ev.endTime().toString());
					m.put("allDay", ev.allDay());
					m.put("recurring", ev.recurring());
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "List Nextcloud CalDAV VTODO tasks (including 1-level subtasks with parentUid/parentSummary) filtered by open/completed status, task list name, or search keyword")
	public List<Map<String, Object>> listNextcloudTasks(
			@ToolParam(description = "If true (default), return only open tasks; if false, return all tasks", required = false) @Nullable Boolean openOnly,
			@ToolParam(description = "Optional task list display name (matched case-insensitively)", required = false) @Nullable String calendarName,
			@ToolParam(description = "Optional search keyword matching summary or description", required = false) @Nullable String search,
			@ToolParam(description = "Maximum number of tasks to return (default 50)", required = false) @Nullable Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 50;
		String statusFilter = (openOnly == null || openOnly) ? "OPEN" : "ALL";
		UUID calId = resolveCalendarIdByName(calendarName);

		List<CalDavTask> tasks = calDavSyncService.listTasks(calId, statusFilter, search);
		Map<String, String> summaryByUid = new HashMap<>();
		for (CalDavTask p : calDavSyncService.listTopLevelParentCandidates()) {
			summaryByUid.put(p.getUid(), p.getSummary());
		}

		return tasks.stream()
				.limit(max)
				.map(t -> {
					Map<String, Object> m = toTaskMap(t);
					if (t.getParentUid() != null) {
						m.put("parentSummary", summaryByUid.get(t.getParentUid()));
					}
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Create a new VTODO task (or 1-level subtask under an existing top-level task) on Nextcloud CalDAV and cache it locally in SLM")
	public Map<String, Object> createNextcloudTask(
			@ToolParam(description = "Task summary / title") String summary,
			@ToolParam(description = "Optional task list UUID (use listCalDavCalendars to look up)", required = false) @Nullable String calendarId,
			@ToolParam(description = "Optional task list display name if calendarId is omitted", required = false) @Nullable String calendarName,
			@ToolParam(description = "Optional due date in format YYYY-MM-DD", required = false) @Nullable String dueDateStr,
			@ToolParam(description = "Optional RFC 5545 priority (0=none, 1=high, 5=medium, 9=low)", required = false) @Nullable Integer priority,
			@ToolParam(description = "Optional task description / notes", required = false) @Nullable String description,
			@ToolParam(description = "Optional parent task UUID to create a 1-level subtask (must be a top-level task)", required = false) @Nullable String parentTaskId,
			@ToolParam(description = "Optional parent task summary matched case-insensitively among open top-level tasks (e.g. 'Anrufe')", required = false) @Nullable String parentTaskSummary) {

		UUID resolvedParentId = null;
		if (parentTaskId != null && !parentTaskId.isBlank()) {
			resolvedParentId = UUID.fromString(parentTaskId.trim());
		} else if (parentTaskSummary != null && !parentTaskSummary.isBlank()) {
			String needle = parentTaskSummary.trim().toLowerCase(Locale.ROOT);
			List<CalDavTask> candidates = calDavSyncService.listTopLevelParentCandidates();
			resolvedParentId = candidates.stream()
					.filter(t -> t.getSummary().equalsIgnoreCase(needle))
					.findFirst()
					.or(() -> candidates.stream()
							.filter(t -> t.getSummary().toLowerCase(Locale.ROOT).contains(needle))
							.findFirst())
					.map(t -> Objects.requireNonNull(t.getId()))
					.orElseThrow(() -> new IllegalArgumentException(
							"Top-level parent task not found with summary: " + parentTaskSummary));
		}

		UUID resolvedCalId;
		if (calendarId != null && !calendarId.isBlank()) {
			resolvedCalId = UUID.fromString(calendarId.trim());
		} else if (calendarName != null && !calendarName.isBlank()) {
			resolvedCalId = resolveCalendarIdByName(calendarName);
			if (resolvedCalId == null) {
				throw new IllegalArgumentException("Task calendar not found with name: " + calendarName);
			}
		} else {
			resolvedCalId = calDavCalendarRepo.findByEnabledTrueAndSupportsTasksTrueOrderByDisplayNameAsc().stream()
					.findFirst()
					.map(c -> Objects.requireNonNull(c.getId()))
					.orElseThrow(() -> new IllegalStateException("No enabled Nextcloud task list found. Run syncCalDavNow first."));
		}

		LocalDate dueDate = (dueDateStr != null && !dueDateStr.isBlank()) ? LocalDate.parse(dueDateStr.trim()) : null;
		int prio = priority != null ? priority : 0;
		CalDavTask saved = calDavSyncService.createTask(resolvedCalId, summary, description, dueDate, prio, resolvedParentId);
		Map<String, Object> res = toTaskMap(saved);
		res.put("statusResult", "SUCCESS");
		return res;
	}

	@Tool(description = "Toggle a Nextcloud CalDAV task between COMPLETED and NEEDS-ACTION and push the change back to Nextcloud")
	public Map<String, Object> toggleNextcloudTaskCompleted(
			@ToolParam(description = "UUID of the CalDAV task (from listNextcloudTasks)") String taskId) {
		CalDavTask updated = calDavSyncService.toggleTaskCompleted(UUID.fromString(taskId.trim()));
		Map<String, Object> res = toTaskMap(updated);
		res.put("statusResult", "SUCCESS");
		return res;
	}

	@Tool(description = "Trigger an immediate Nextcloud CalDAV sync of all discovered calendars and task lists")
	public Map<String, Object> syncCalDavNow(
			@ToolParam(description = "If true, ignore CTag/ETag cache and force a full re-sync (default false)", required = false) @Nullable Boolean forceFull) {
		SyncSummary summary = calDavSyncService.syncAll(Boolean.TRUE.equals(forceFull));
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("calendarsDiscovered", summary.calendarsDiscovered());
		res.put("calendarsSynced", summary.calendarsSynced());
		res.put("calendarsSkippedUnchanged", summary.calendarsSkippedUnchanged());
		res.put("eventsUpserted", summary.eventsUpserted());
		res.put("tasksUpserted", summary.tasksUpserted());
		res.put("itemsDeleted", summary.itemsDeleted());
		res.put("errors", summary.errors());
		res.put("status", summary.errors().isEmpty() ? "SUCCESS" : "PARTIAL");
		return res;
	}

	private @Nullable UUID resolveCalendarIdByName(@Nullable String calendarName) {
		if (calendarName == null || calendarName.isBlank()) {
			return null;
		}
		String needle = calendarName.trim().toLowerCase(Locale.ROOT);
		List<CalDavCalendar> all = calDavCalendarRepo.findAllByOrderByDisplayNameAsc();
		return all.stream()
				.filter(c -> c.getDisplayName().equalsIgnoreCase(needle))
				.findFirst()
				.or(() -> all.stream()
						.filter(c -> c.getDisplayName().toLowerCase(Locale.ROOT).contains(needle))
						.findFirst())
				.map(CalDavCalendar::getId)
				.orElse(null);
	}

	private static Map<String, Object> toTaskMap(CalDavTask t) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", String.valueOf(t.getId()));
		m.put("uid", t.getUid());
		m.put("calendarName", t.getCalendar().getDisplayName());
		m.put("summary", t.getSummary());
		m.put("description", t.getDescription());
		m.put("status", t.getStatus());
		m.put("completed", t.isCompleted());
		m.put("overdue", t.isOverdue());
		m.put("priority", t.getPriority());
		m.put("priorityLabel", t.getPriorityLabel());
		m.put("percentComplete", t.getPercentComplete());
		m.put("dueDate", t.getDueDate() != null ? t.getDueDate().toString() : null);
		m.put("completedAt", t.getCompletedAt() != null ? t.getCompletedAt().toString() : null);
		m.put("categories", t.getCategories());
		m.put("parentUid", t.getParentUid());
		return m;
	}
}
