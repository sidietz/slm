package de.oberamsystems.slm.controller;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.config.CalDavProperties;
import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.CalDavCalendar;
import de.oberamsystems.slm.model.CalDavCalendarRepository;
import de.oberamsystems.slm.model.CalDavEventRepository;
import de.oberamsystems.slm.model.CalDavTask;
import de.oberamsystems.slm.model.CalDavTaskRepository;
import de.oberamsystems.slm.service.CalDavSyncService;
import de.oberamsystems.slm.service.CalDavSyncService.CalendarEventView;
import de.oberamsystems.slm.service.CalDavSyncService.SyncSummary;
import de.oberamsystems.slm.service.CalDavSyncService.TaskGroup;

@Controller
public class CalendarController {

	private final CalDavProperties properties;
	private final CalDavSyncService syncService;
	private final CalDavCalendarRepository calendarRepo;
	private final CalDavEventRepository eventRepo;
	private final CalDavTaskRepository taskRepo;

	public CalendarController(
			CalDavProperties properties,
			CalDavSyncService syncService,
			CalDavCalendarRepository calendarRepo,
			CalDavEventRepository eventRepo,
			CalDavTaskRepository taskRepo) {
		this.properties = properties;
		this.syncService = syncService;
		this.calendarRepo = calendarRepo;
		this.eventRepo = eventRepo;
		this.taskRepo = taskRepo;
	}

	@GetMapping("/calendar")
	public String viewCalendar(
			@RequestParam(defaultValue = "CALENDAR") String tab,
			@RequestParam(required = false) @Nullable UUID calendarId,
			@RequestParam(defaultValue = "OPEN") String taskStatus,
			@RequestParam(required = false) @Nullable String q,
			Model model) {

		String activeTab = tab.trim().toUpperCase(Locale.ROOT);
		if (!activeTab.equals("CALENDAR") && !activeTab.equals("TASKS") && !activeTab.equals("SYNC")) {
			activeTab = "CALENDAR";
		}

		List<CalDavCalendar> calendars = calendarRepo.findAllByOrderByDisplayNameAsc();
		List<CalDavCalendar> enabledCalendars = calendars.stream().filter(CalDavCalendar::isEnabled).toList();
		List<CalDavCalendar> taskCalendars = calendarRepo.findByEnabledTrueAndSupportsTasksTrueOrderByDisplayNameAsc();

		Map<String, Long> eventCounts = new HashMap<>();
		Map<String, Long> taskCounts = new HashMap<>();
		for (CalDavCalendar cal : calendars) {
			UUID id = Objects.requireNonNull(cal.getId());
			eventCounts.put(id.toString(), eventRepo.countByCalendarId(id));
			taskCounts.put(id.toString(), taskRepo.countByCalendarId(id));
		}

		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		List<CalendarEventView> upcoming7d = syncService.getExpandedEvents(now, now.plusDays(7), calendarId);

		List<CalDavTask> allEnabledTasks = taskRepo.findAllFromEnabledCalendarsOrdered();
		long openTaskCount = allEnabledTasks.stream()
				.filter(t -> !t.isCompleted() && !"CANCELLED".equalsIgnoreCase(t.getStatus()))
				.count();
		long overdueTaskCount = allEnabledTasks.stream()
				.filter(CalDavTask::isOverdue)
				.count();

		List<CalDavTask> filteredTasks = syncService.listTasks(calendarId, taskStatus, q);
		List<TaskGroup> taskGroups = syncService.listTaskGroups(calendarId, taskStatus, q);
		List<CalDavTask> topLevelParentCandidates = syncService.listTopLevelParentCandidates();

		model.addAttribute("caldavConfigured", properties.isConfigured());
		model.addAttribute("caldavHomeUrl", properties.resolveCalendarHomeUrl());
		model.addAttribute("activeTab", activeTab);
		model.addAttribute("selectedCalendarId", calendarId);
		model.addAttribute("selectedTaskStatus", taskStatus.trim().toUpperCase(Locale.ROOT));
		model.addAttribute("searchQuery", q != null ? q : "");

		model.addAttribute("calendars", calendars);
		model.addAttribute("enabledCalendars", enabledCalendars);
		model.addAttribute("taskCalendars", taskCalendars);
		model.addAttribute("eventCounts", eventCounts);
		model.addAttribute("taskCounts", taskCounts);
		model.addAttribute("upcoming7d", upcoming7d);
		model.addAttribute("tasks", filteredTasks);
		model.addAttribute("taskGroups", taskGroups);
		model.addAttribute("topLevelParentCandidates", topLevelParentCandidates);
		model.addAttribute("upcoming7dCount", upcoming7d.size());
		model.addAttribute("openTaskCount", openTaskCount);
		model.addAttribute("overdueTaskCount", overdueTaskCount);
		return "calendar";
	}

	@GetMapping("/calendar/api/events")
	@ResponseBody
	public List<Map<String, Object>> getEventsJson(
			@RequestParam String start,
			@RequestParam String end,
			@RequestParam(required = false) @Nullable UUID calendarId) {

		OffsetDateTime from = parseIsoDateTime(start, OffsetDateTime.now(TimeZoneConfig.getZoneId()).minusMonths(1));
		OffsetDateTime to = parseIsoDateTime(end, OffsetDateTime.now(TimeZoneConfig.getZoneId()).plusMonths(2));

		List<CalendarEventView> events = syncService.getExpandedEvents(from, to, calendarId);
		List<Map<String, Object>> feed = new ArrayList<>(events.size());
		for (CalendarEventView ev : events) {
			Map<String, Object> item = new LinkedHashMap<>();
			item.put("id", ev.eventId().toString() + "_" + ev.startTime().toEpochSecond());
			item.put("title", ev.summary());
			if (ev.allDay()) {
				item.put("start", ev.startTime().toLocalDate().toString());
				item.put("end", ev.endTime().toLocalDate().toString());
				item.put("allDay", true);
			} else {
				item.put("start", ev.startTime().toString());
				item.put("end", ev.endTime().toString());
				item.put("allDay", false);
			}
			item.put("backgroundColor", ev.color());
			item.put("borderColor", ev.color());

			Map<String, Object> ext = new LinkedHashMap<>();
			ext.put("calendarName", ev.calendarName());
			ext.put("description", ev.description() != null ? ev.description() : "");
			ext.put("location", ev.location() != null ? ev.location() : "");
			ext.put("recurring", ev.recurring());
			ext.put("rrule", ev.rrule() != null ? ev.rrule() : "");
			ext.put("status", ev.status() != null ? ev.status() : "");
			ext.put("categories", ev.categories() != null ? ev.categories() : "");
			item.put("extendedProps", ext);
			feed.add(item);
		}
		return feed;
	}

	@PostMapping("/calendar/sync")
	public String triggerSync(
			@RequestParam(defaultValue = "false") boolean force,
			@RequestParam(defaultValue = "CALENDAR") String tab,
			RedirectAttributes redirectAttributes) {
		try {
			SyncSummary res = syncService.syncAll(force);
			String msg = String.format(
					"CalDAV sync complete: %d calendar(s) discovered (%d synced, %d unchanged), %d event(s) & %d task(s) updated, %d removed.",
					res.calendarsDiscovered(), res.calendarsSynced(), res.calendarsSkippedUnchanged(),
					res.eventsUpserted(), res.tasksUpserted(), res.itemsDeleted());
			if (!res.errors().isEmpty()) {
				redirectAttributes.addFlashAttribute("errorMessage",
						msg + " Errors: " + String.join("; ", res.errors()));
			} else {
				redirectAttributes.addFlashAttribute("successMessage", msg);
			}
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "CalDAV sync failed: " + ex.getMessage());
		}
		redirectAttributes.addAttribute("tab", tab);
		return "redirect:/calendar";
	}

	@PostMapping("/calendar/calendars/{id}/toggle")
	public String toggleCalendar(
			@PathVariable UUID id,
			RedirectAttributes redirectAttributes) {
		try {
			CalDavCalendar cal = syncService.toggleCalendarEnabled(id);
			redirectAttributes.addFlashAttribute("successMessage",
					"Calendar '" + cal.getDisplayName() + "' " + (cal.isEnabled() ? "enabled." : "disabled."));
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		redirectAttributes.addAttribute("tab", "SYNC");
		return "redirect:/calendar";
	}

	@PostMapping("/calendar/tasks")
	public String createTask(
			@RequestParam UUID calendarId,
			@RequestParam String summary,
			@RequestParam(required = false) @Nullable String description,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate dueDate,
			@RequestParam(defaultValue = "0") int priority,
			@RequestParam(required = false) @Nullable UUID parentTaskId,
			RedirectAttributes redirectAttributes) {
		try {
			CalDavTask task = syncService.createTask(calendarId, summary, description, dueDate, priority, parentTaskId);
			redirectAttributes.addFlashAttribute("successMessage",
					"Created " + (parentTaskId != null ? "subtask" : "task")
							+ " '" + task.getSummary() + "' on Nextcloud.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to create task: " + ex.getMessage());
		}
		redirectAttributes.addAttribute("tab", "TASKS");
		return "redirect:/calendar";
	}

	@PostMapping("/calendar/tasks/{id}/toggle")
	public String toggleTask(
			@PathVariable UUID id,
			@RequestParam(defaultValue = "OPEN") String taskStatus,
			@RequestParam(required = false) @Nullable UUID calendarId,
			RedirectAttributes redirectAttributes) {
		try {
			CalDavTask task = syncService.toggleTaskCompleted(id);
			redirectAttributes.addFlashAttribute("successMessage",
					"Marked '" + task.getSummary() + "' as " + (task.isCompleted() ? "Completed" : "Open") + " on Nextcloud.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to update task: " + ex.getMessage());
		}
		redirectAttributes.addAttribute("tab", "TASKS");
		redirectAttributes.addAttribute("taskStatus", taskStatus);
		if (calendarId != null) {
			redirectAttributes.addAttribute("calendarId", calendarId.toString());
		}
		return "redirect:/calendar";
	}

	private static OffsetDateTime parseIsoDateTime(String value, OffsetDateTime fallback) {
		try {
			return OffsetDateTime.parse(value.trim());
		} catch (DateTimeParseException ex) {
			try {
				return LocalDate.parse(value.trim().substring(0, Math.min(10, value.trim().length())))
						.atStartOfDay(TimeZoneConfig.getZoneId()).toOffsetDateTime();
			} catch (Exception ignored) {
				return fallback;
			}
		}
	}
}
