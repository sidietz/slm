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

import de.oberamsystems.slm.config.CalDavProperties;
import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.converter.StringToOffsetDateTimeConverter;
import de.oberamsystems.slm.model.CalDavCalendar;
import de.oberamsystems.slm.model.CalDavCalendarRepository;
import de.oberamsystems.slm.model.CalDavEvent;
import de.oberamsystems.slm.model.CalDavTask;
import de.oberamsystems.slm.model.CalendarEvent;
import de.oberamsystems.slm.model.CalendarEventRepository;
import de.oberamsystems.slm.service.CalDavSyncService;
import de.oberamsystems.slm.service.CalDavSyncService.CalendarEventView;
import de.oberamsystems.slm.service.CalDavSyncService.SyncSummary;
import de.oberamsystems.slm.service.DailyBriefingService;
import de.oberamsystems.slm.service.DailyBriefingService.DailyBriefing;

@Service
public class McpCalendarTools {

	@Autowired
	private CalendarEventRepository calendarEventRepo;

	@Autowired
	private CalDavCalendarRepository calDavCalendarRepo;

	@Autowired
	private CalDavSyncService calDavSyncService;

	@Autowired
	private DailyBriefingService dailyBriefingService;

	@Autowired
	private CalDavProperties calDavProperties;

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
					m.put("eventsReadOnly", calDavProperties.isCalendarReadOnly());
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

	@Tool(description = "Get the unified SLM Daily Briefing (today's Nextcloud & local events, overdue & due-today tasks, 7-day milestones & medical appointments, 14-day university exams, due scheduled bills, and pending habits)")
	public Map<String, Object> getDailyBriefing(
			@ToolParam(description = "Optional target date in YYYY-MM-DD format (defaults to today)", required = false) @Nullable String dateStr) {
		LocalDate date = (dateStr != null && !dateStr.isBlank())
				? LocalDate.parse(dateStr.trim())
				: LocalDate.now(TimeZoneConfig.getZoneId());
		DailyBriefing b = dailyBriefingService.buildForDate(date, 0);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("date", b.date().toString());
		res.put("todayEventCount", b.totalTodayEventsCount());
		res.put("todayCalDavEvents", b.todayCalDavEvents().stream().map(ev -> Map.of(
				"summary", ev.summary(),
				"calendar", ev.calendarName(),
				"start", ev.startTime().toString(),
				"end", ev.endTime().toString(),
				"allDay", ev.allDay())).toList());
		res.put("overdueTaskCount", b.overdueTasks().size());
		res.put("overdueTasks", b.overdueTasks().stream().map(McpCalendarTools::toTaskMap).toList());
		res.put("dueTodayTaskCount", b.dueTodayTasks().size());
		res.put("dueTodayTasks", b.dueTodayTasks().stream().map(McpCalendarTools::toTaskMap).toList());
		res.put("upcomingMilestones7d", b.upcomingMilestones().stream().map(m -> Map.of(
				"title", m.getTitle(),
				"daysUntilNext", m.getDaysUntilNext() != null ? m.getDaysUntilNext() : 0)).toList());
		res.put("upcomingAppointments7dCount", b.upcomingAppointments().size());
		res.put("upcomingExams14dCount", b.upcomingExams().size());
		res.put("dueBillsCount", b.dueBills().size());
		res.put("habitsCompletedToday", b.habitsCompletedTodayCount());
		res.put("totalHabits", b.totalHabitCount());
		res.put("habitsPendingToday", b.habitsPendingToday().stream().map(h -> h.getName()).toList());
		return res;
	}

	@Tool(description = "Create a new VEVENT on Nextcloud CalDAV and cache it locally in SLM (requires slm.caldav.calendar-read-only=false)")
	public Map<String, Object> createNextcloudEvent(
			@ToolParam(description = "Event summary / title") String summary,
			@ToolParam(description = "Start time in YYYY-MM-DDTHH:mm (or YYYY-MM-DD if allDay=true)") String startStr,
			@ToolParam(description = "End time in YYYY-MM-DDTHH:mm (or YYYY-MM-DD if allDay=true)") String endStr,
			@ToolParam(description = "Whether this is an all-day event (default false)", required = false) @Nullable Boolean allDay,
			@ToolParam(description = "Optional calendar display name (defaults to first enabled VEVENT calendar)", required = false) @Nullable String calendarName,
			@ToolParam(description = "Optional event location", required = false) @Nullable String location,
			@ToolParam(description = "Optional event description", required = false) @Nullable String description) {
		UUID calId = resolveEventCalendarId(calendarName);
		boolean isAllDay = Boolean.TRUE.equals(allDay);
		OffsetDateTime start = parseFlexibleDateTime(startStr, isAllDay);
		OffsetDateTime end = parseFlexibleDateTime(endStr, isAllDay);
		CalDavEvent saved = calDavSyncService.createEvent(calId, summary, description, location, start, end, isAllDay);
		Map<String, Object> res = toCalDavEventMap(saved);
		res.put("statusResult", "SUCCESS");
		return res;
	}

	@Tool(description = "Update an existing Nextcloud CalDAV event (summary, start/end, location, description) and push via PUT (requires slm.caldav.calendar-read-only=false)")
	public Map<String, Object> updateNextcloudEvent(
			@ToolParam(description = "UUID of the CalDavEvent (from getNextcloudEvents)") String eventId,
			@ToolParam(description = "Updated event summary / title") String summary,
			@ToolParam(description = "Updated start time in YYYY-MM-DDTHH:mm (or YYYY-MM-DD if allDay=true)") String startStr,
			@ToolParam(description = "Updated end time in YYYY-MM-DDTHH:mm (or YYYY-MM-DD if allDay=true)") String endStr,
			@ToolParam(description = "Whether this is an all-day event (default false)", required = false) @Nullable Boolean allDay,
			@ToolParam(description = "Optional updated location (blank clears location)", required = false) @Nullable String location,
			@ToolParam(description = "Optional updated description (blank clears description)", required = false) @Nullable String description) {
		boolean isAllDay = Boolean.TRUE.equals(allDay);
		OffsetDateTime start = parseFlexibleDateTime(startStr, isAllDay);
		OffsetDateTime end = parseFlexibleDateTime(endStr, isAllDay);
		CalDavEvent updated = calDavSyncService.updateEvent(
				UUID.fromString(eventId.trim()), summary, description, location, start, end, isAllDay);
		Map<String, Object> res = toCalDavEventMap(updated);
		res.put("statusResult", "SUCCESS");
		return res;
	}

	@Tool(description = "Delete a Nextcloud CalDAV event by UUID (sends HTTP DELETE to Nextcloud and removes local cache; requires slm.caldav.calendar-read-only=false)")
	public Map<String, Object> deleteNextcloudEvent(
			@ToolParam(description = "UUID of the CalDavEvent to delete") String eventId) {
		UUID id = UUID.fromString(eventId.trim());
		calDavSyncService.deleteEvent(id);
		return Map.of("eventId", id.toString(), "status", "DELETED");
	}

	@Tool(description = "Update a Nextcloud CalDAV VTODO task's summary, description, due date, priority, or 1-level parent task")
	public Map<String, Object> updateNextcloudTask(
			@ToolParam(description = "UUID of the CalDavTask (from listNextcloudTasks)") String taskId,
			@ToolParam(description = "Updated task summary / title") String summary,
			@ToolParam(description = "Optional updated description", required = false) @Nullable String description,
			@ToolParam(description = "Optional due date in YYYY-MM-DD format (omit to clear due date)", required = false) @Nullable String dueDateStr,
			@ToolParam(description = "Priority 0=none, 1=high, 5=medium, 9=low (default 0)", required = false) @Nullable Integer priority,
			@ToolParam(description = "Optional UUID of a top-level parent task to nest under (omit to make top-level)", required = false) @Nullable String parentTaskId) {
		LocalDate dueDate = (dueDateStr != null && !dueDateStr.isBlank()) ? LocalDate.parse(dueDateStr.trim()) : null;
		int prio = priority != null ? priority : 0;
		UUID parentUuid = (parentTaskId != null && !parentTaskId.isBlank()) ? UUID.fromString(parentTaskId.trim()) : null;
		CalDavTask updated = calDavSyncService.updateTask(
				UUID.fromString(taskId.trim()), summary, description, dueDate, prio, parentUuid);
		Map<String, Object> res = toTaskMap(updated);
		res.put("statusResult", "SUCCESS");
		return res;
	}

	@Tool(description = "Delete a Nextcloud CalDAV VTODO task by UUID (sends HTTP DELETE to Nextcloud and removes local cache)")
	public Map<String, Object> deleteNextcloudTask(
			@ToolParam(description = "UUID of the CalDavTask to delete") String taskId) {
		UUID id = UUID.fromString(taskId.trim());
		calDavSyncService.deleteTask(id);
		return Map.of("taskId", id.toString(), "status", "DELETED");
	}

	private UUID resolveEventCalendarId(@Nullable String calendarName) {
		if (calendarName != null && !calendarName.isBlank()) {
			UUID found = resolveCalendarIdByName(calendarName);
			if (found == null) {
				throw new IllegalArgumentException("Calendar not found with name: " + calendarName);
			}
			return found;
		}
		return calDavCalendarRepo.findAllByOrderByDisplayNameAsc().stream()
				.filter(c -> c.isEnabled() && c.isSupportsEvents())
				.findFirst()
				.map(c -> Objects.requireNonNull(c.getId()))
				.orElseThrow(() -> new IllegalStateException("No enabled Nextcloud event calendar found. Run syncCalDavNow first."));
	}

	private static OffsetDateTime parseFlexibleDateTime(String raw, boolean allDay) {
		String trimmed = raw.trim();
		if (allDay || trimmed.length() == 10) {
			return LocalDate.parse(trimmed.substring(0, 10))
					.atStartOfDay(TimeZoneConfig.getZoneId()).toOffsetDateTime();
		}
		OffsetDateTime parsed = StringToOffsetDateTimeConverter.parse(trimmed);
		if (parsed == null) {
			throw new IllegalArgumentException("Invalid datetime: " + raw);
		}
		return parsed;
	}

	private static Map<String, Object> toCalDavEventMap(CalDavEvent e) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", String.valueOf(e.getId()));
		m.put("uid", e.getUid());
		m.put("calendarName", e.getCalendar().getDisplayName());
		m.put("summary", e.getSummary());
		m.put("description", e.getDescription());
		m.put("location", e.getLocation());
		m.put("start", e.getStartTime().toString());
		m.put("end", e.getEndTime().toString());
		m.put("allDay", e.isAllDay());
		return m;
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
