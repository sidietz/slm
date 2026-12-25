package de.oberamsystems.slm.controller;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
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
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.config.CalDavProperties;
import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountingScheduledTx;
import de.oberamsystems.slm.model.Appointment;
import de.oberamsystems.slm.model.AppointmentRepository;
import de.oberamsystems.slm.model.CalDavCalendar;
import de.oberamsystems.slm.model.CalDavCalendarRepository;
import de.oberamsystems.slm.model.CalDavEvent;
import de.oberamsystems.slm.model.CalDavEventRepository;
import de.oberamsystems.slm.model.CalDavTask;
import de.oberamsystems.slm.model.CalDavTaskRepository;
import de.oberamsystems.slm.model.Course;
import de.oberamsystems.slm.model.CourseRepository;
import de.oberamsystems.slm.model.HumanEvent;
import de.oberamsystems.slm.model.HumanEventRepository;
import de.oberamsystems.slm.service.AccountingScheduledService;
import de.oberamsystems.slm.service.CalDavSyncService;
import de.oberamsystems.slm.service.CalDavSyncService.CalendarEventView;
import de.oberamsystems.slm.service.CalDavSyncService.SyncSummary;
import de.oberamsystems.slm.service.CalDavSyncService.TaskGroup;

@Controller
public class CalendarController {

	private static final int MAX_BILL_PROJECTIONS_PER_SCHEDULE = 60;

	public record MoveEventRequest(@Nullable String start, @Nullable String end, @Nullable Boolean allDay) {
	}

	private final CalDavProperties properties;
	private final CalDavSyncService syncService;
	private final CalDavCalendarRepository calendarRepo;
	private final CalDavEventRepository eventRepo;
	private final CalDavTaskRepository taskRepo;
	private final HumanEventRepository humanEventRepo;
	private final AppointmentRepository appointmentRepo;
	private final CourseRepository courseRepo;
	private final AccountingScheduledService accountingScheduledService;

	public CalendarController(
			CalDavProperties properties,
			CalDavSyncService syncService,
			CalDavCalendarRepository calendarRepo,
			CalDavEventRepository eventRepo,
			CalDavTaskRepository taskRepo,
			HumanEventRepository humanEventRepo,
			AppointmentRepository appointmentRepo,
			CourseRepository courseRepo,
			AccountingScheduledService accountingScheduledService) {
		this.properties = properties;
		this.syncService = syncService;
		this.calendarRepo = calendarRepo;
		this.eventRepo = eventRepo;
		this.taskRepo = taskRepo;
		this.humanEventRepo = humanEventRepo;
		this.appointmentRepo = appointmentRepo;
		this.courseRepo = courseRepo;
		this.accountingScheduledService = accountingScheduledService;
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
		List<CalDavCalendar> eventCalendars = enabledCalendars.stream().filter(CalDavCalendar::isSupportsEvents).toList();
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
		model.addAttribute("caldavCalendarReadOnly", properties.isCalendarReadOnly());
		model.addAttribute("caldavCalendarWritable", properties.isCalendarWritable());
		model.addAttribute("caldavHomeUrl", properties.resolveCalendarHomeUrl());
		model.addAttribute("activeTab", activeTab);
		model.addAttribute("selectedCalendarId", calendarId);
		model.addAttribute("selectedTaskStatus", taskStatus.trim().toUpperCase(Locale.ROOT));
		model.addAttribute("searchQuery", q != null ? q : "");

		model.addAttribute("calendars", calendars);
		model.addAttribute("enabledCalendars", enabledCalendars);
		model.addAttribute("eventCalendars", eventCalendars);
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
			@RequestParam(required = false) @Nullable UUID calendarId,
			@RequestParam(defaultValue = "true") boolean includeBirthdays,
			@RequestParam(defaultValue = "true") boolean includeAppointments,
			@RequestParam(defaultValue = "true") boolean includeExams,
			@RequestParam(defaultValue = "true") boolean includeBills) {

		ZoneId zone = TimeZoneConfig.getZoneId();
		OffsetDateTime from = parseIsoDateTime(start, OffsetDateTime.now(zone).minusMonths(1));
		OffsetDateTime to = parseIsoDateTime(end, OffsetDateTime.now(zone).plusMonths(2));
		LocalDate fromDate = from.atZoneSameInstant(zone).toLocalDate();
		LocalDate toDate = to.atZoneSameInstant(zone).toLocalDate();

		List<Map<String, Object>> feed = new ArrayList<>();

		// 1. Nextcloud CalDAV events
		List<CalendarEventView> events = syncService.getExpandedEvents(from, to, calendarId);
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
			boolean canDrag = properties.isCalendarWritable() && !ev.recurring();
			item.put("editable", canDrag);

			Map<String, Object> ext = new LinkedHashMap<>();
			ext.put("source", "CALDAV");
			ext.put("eventId", ev.eventId().toString());
			ext.put("calendarId", ev.calendarId().toString());
			ext.put("calendarName", ev.calendarName());
			ext.put("description", ev.description() != null ? ev.description() : "");
			ext.put("location", ev.location() != null ? ev.location() : "");
			ext.put("recurring", ev.recurring());
			ext.put("rrule", ev.rrule() != null ? ev.rrule() : "");
			ext.put("status", ev.status() != null ? ev.status() : "");
			ext.put("categories", ev.categories() != null ? ev.categories() : "");
			ext.put("editable", properties.isCalendarWritable());
			ext.put("startLocal", ev.startTime().atZoneSameInstant(zone).toLocalDateTime().toString().substring(0, 16));
			ext.put("endLocal", ev.endTime().atZoneSameInstant(zone).toLocalDateTime().toString().substring(0, 16));
			ext.put("startDate", ev.startTime().atZoneSameInstant(zone).toLocalDate().toString());
			ext.put("endDate", ev.endTime().atZoneSameInstant(zone).toLocalDate().toString());
			item.put("extendedProps", ext);
			feed.add(item);
		}

		// 2. SLM Native Overlay: Birthdays & Milestones (HumanEvent)
		if (includeBirthdays) {
			for (HumanEvent he : humanEventRepo.findAllByOrderByDaysUntilNextAsc()) {
				LocalDate occ = resolveHumanEventDateInWindow(he, fromDate, toDate);
				if (occ == null) {
					continue;
				}
				Map<String, Object> item = new LinkedHashMap<>();
				item.put("id", "birthday_" + he.getId() + "_" + occ);
				item.put("title", "🎂 " + he.getTitle());
				item.put("start", occ.toString());
				item.put("end", occ.plusDays(1).toString());
				item.put("allDay", true);
				item.put("backgroundColor", "#ec4899");
				item.put("borderColor", "#ec4899");
				item.put("editable", false);

				Map<String, Object> ext = new LinkedHashMap<>();
				ext.put("source", "BIRTHDAY");
				ext.put("calendarName", "SLM · Birthdays & Milestones");
				ext.put("description", he.getEventType() != null ? he.getEventType().getDisplayName() : "Milestone");
				ext.put("location", "");
				ext.put("recurring", true);
				ext.put("editable", false);
				ext.put("linkUrl", "/human-events");
				item.put("extendedProps", ext);
				feed.add(item);
			}
		}

		// 3. SLM Native Overlay: Medical Appointments
		if (includeAppointments) {
			for (Appointment appt : appointmentRepo.findByStartBetween(from, to, Sort.by(Sort.Direction.ASC, "start"))) {
				if (appt.getStart() == null) {
					continue;
				}
				String doctorLabel = appt.getDoctor() != null
						? (appt.getDoctor().getFirstname() + " " + appt.getDoctor().getLastname()).trim()
						: "Doctor Appointment";
				OffsetDateTime endDt = appt.getEnd() != null ? appt.getEnd() : appt.getStart().plusHours(1);

				Map<String, Object> item = new LinkedHashMap<>();
				item.put("id", "appointment_" + appt.getId());
				item.put("title", "🩺 " + doctorLabel);
				item.put("start", appt.getStart().toString());
				item.put("end", endDt.toString());
				item.put("allDay", false);
				item.put("backgroundColor", "#0d9488");
				item.put("borderColor", "#0d9488");
				item.put("editable", false);

				Map<String, Object> ext = new LinkedHashMap<>();
				ext.put("source", "APPOINTMENT");
				ext.put("calendarName", "SLM · Medical Appointments");
				ext.put("description", appt.getComment() != null ? appt.getComment() : "");
				ext.put("location", appt.getDoctor() != null && appt.getDoctor().getSpeciality() != null
						? appt.getDoctor().getSpeciality().getTitle()
						: "");
				ext.put("recurring", false);
				ext.put("editable", false);
				ext.put("linkUrl", "/appointments");
				item.put("extendedProps", ext);
				feed.add(item);
			}
		}

		// 4. SLM Native Overlay: University Exams
		if (includeExams) {
			for (Course course : courseRepo.findByExamDateBetweenOrderByExamDateAsc(from, to)) {
				if (course.getExamDate() == null) {
					continue;
				}
				Map<String, Object> item = new LinkedHashMap<>();
				item.put("id", "exam_" + course.getId());
				item.put("title", "🎓 Exam: " + course.getTitle());
				item.put("start", course.getExamDate().toString());
				item.put("end", course.getExamDate().plusHours(2).toString());
				item.put("allDay", false);
				item.put("backgroundColor", "#0284c7");
				item.put("borderColor", "#0284c7");
				item.put("editable", false);

				Map<String, Object> ext = new LinkedHashMap<>();
				ext.put("source", "EXAM");
				ext.put("calendarName", "SLM · University Exams");
				ext.put("description", (course.getCode() != null ? course.getCode() + " · " : "")
						+ (course.getSemester() != null ? course.getSemester() : ""));
				ext.put("location", course.getExamLocation() != null ? course.getExamLocation() : "");
				ext.put("recurring", false);
				ext.put("editable", false);
				ext.put("linkUrl", "/courses/" + course.getId());
				item.put("extendedProps", ext);
				feed.add(item);
			}
		}

		// 5. SLM Native Overlay: Scheduled Accounting Bills / Income
		if (includeBills) {
			try {
				for (AccountingScheduledTx sched : accountingScheduledService.listAll()) {
					if (!sched.isActive()) {
						continue;
					}
					LocalDate cursor = sched.getNextRunDate();
					int safety = 0;
					while (cursor != null && !cursor.isAfter(toDate) && safety < MAX_BILL_PROJECTIONS_PER_SCHEDULE) {
						if (sched.getEndDate() != null && cursor.isAfter(sched.getEndDate())) {
							break;
						}
						if (!cursor.isBefore(fromDate)) {
							Map<String, Object> item = new LinkedHashMap<>();
							item.put("id", "bill_" + sched.getId() + "_" + cursor);
							String amountStr = sched.getAmount() != null ? (" (" + sched.getAmount() + " €)") : "";
							item.put("title", "💶 " + sched.getName() + amountStr);
							item.put("start", cursor.toString());
							item.put("end", cursor.plusDays(1).toString());
							item.put("allDay", true);
							item.put("backgroundColor", "#d97706");
							item.put("borderColor", "#d97706");
							item.put("editable", false);

							Map<String, Object> ext = new LinkedHashMap<>();
							ext.put("source", "BILL");
							ext.put("calendarName", "SLM · Scheduled Bills");
							ext.put("description", sched.getTemplate().getName()
									+ " · " + sched.getFrequency().getDisplayName()
									+ (sched.isAutoPost() ? " (Auto-Post)" : " (Manual)"));
							ext.put("location", "");
							ext.put("recurring", true);
							ext.put("editable", false);
							ext.put("linkUrl", "/accounting/scheduled");
							item.put("extendedProps", ext);
							feed.add(item);
						}
						cursor = sched.getFrequency().advance(cursor);
						safety++;
					}
				}
			} catch (Exception ignored) {
				// No accounting book initialized yet
			}
		}

		return feed;
	}

	@PostMapping("/calendar/events")
	public String createEvent(
			@RequestParam UUID calendarId,
			@RequestParam String summary,
			@RequestParam(required = false) @Nullable String description,
			@RequestParam(required = false) @Nullable String location,
			@RequestParam(defaultValue = "false") boolean allDay,
			@RequestParam(required = false) @Nullable String startDateTime,
			@RequestParam(required = false) @Nullable String endDateTime,
			@RequestParam(required = false) @Nullable String startDate,
			@RequestParam(required = false) @Nullable String endDate,
			RedirectAttributes redirectAttributes) {
		try {
			OffsetDateTime[] range = parseFormEventTimes(allDay, startDateTime, endDateTime, startDate, endDate);
			CalDavEvent created = syncService.createEvent(
					calendarId, summary, description, location, range[0], range[1], allDay);
			redirectAttributes.addFlashAttribute("successMessage",
					"Created event '" + created.getSummary() + "' on Nextcloud.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to create event: " + ex.getMessage());
		}
		redirectAttributes.addAttribute("tab", "CALENDAR");
		return "redirect:/calendar";
	}

	@PostMapping("/calendar/events/{id}/update")
	public String updateEvent(
			@PathVariable UUID id,
			@RequestParam String summary,
			@RequestParam(required = false) @Nullable String description,
			@RequestParam(required = false) @Nullable String location,
			@RequestParam(defaultValue = "false") boolean allDay,
			@RequestParam(required = false) @Nullable String startDateTime,
			@RequestParam(required = false) @Nullable String endDateTime,
			@RequestParam(required = false) @Nullable String startDate,
			@RequestParam(required = false) @Nullable String endDate,
			RedirectAttributes redirectAttributes) {
		try {
			OffsetDateTime[] range = parseFormEventTimes(allDay, startDateTime, endDateTime, startDate, endDate);
			CalDavEvent updated = syncService.updateEvent(
					id, summary, description, location, range[0], range[1], allDay);
			redirectAttributes.addFlashAttribute("successMessage",
					"Updated event '" + updated.getSummary() + "' on Nextcloud.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to update event: " + ex.getMessage());
		}
		redirectAttributes.addAttribute("tab", "CALENDAR");
		return "redirect:/calendar";
	}

	@PostMapping("/calendar/events/{id}/delete")
	public String deleteEvent(
			@PathVariable UUID id,
			RedirectAttributes redirectAttributes) {
		try {
			syncService.deleteEvent(id);
			redirectAttributes.addFlashAttribute("successMessage", "Deleted event from Nextcloud.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to delete event: " + ex.getMessage());
		}
		redirectAttributes.addAttribute("tab", "CALENDAR");
		return "redirect:/calendar";
	}

	@PostMapping("/calendar/api/events/{id}/move")
	@ResponseBody
	public ResponseEntity<Map<String, Object>> moveEvent(
			@PathVariable UUID id,
			@RequestBody MoveEventRequest req) {
		if (properties.isCalendarReadOnly()) {
			return ResponseEntity.status(403).body(Map.of(
					"status", "ERROR",
					"message", "Nextcloud calendar events are read-only (slm.caldav.calendar-read-only=true)."));
		}
		try {
			CalDavEvent existing = eventRepo.findById(id)
					.orElseThrow(() -> new IllegalArgumentException("Event not found: " + id));
			if (existing.getRrule() != null && !existing.getRrule().isBlank()) {
				return ResponseEntity.badRequest().body(Map.of(
						"status", "ERROR",
						"message", "Drag-and-drop rescheduling is disabled for recurring events."));
			}
			boolean allDay = req.allDay() != null ? req.allDay() : existing.isAllDay();
			if (req.start() == null || req.start().isBlank()) {
				return ResponseEntity.badRequest().body(Map.of("status", "ERROR", "message", "Start time is required."));
			}
			OffsetDateTime newStart = parseIsoDateTime(req.start(), existing.getStartTime());
			OffsetDateTime newEnd = (req.end() != null && !req.end().isBlank())
					? parseIsoDateTime(req.end(), allDay ? newStart.plusDays(1) : newStart.plusHours(1))
					: (allDay ? newStart.plusDays(1) : newStart.plusHours(1));

			CalDavEvent updated = syncService.updateEvent(
					id, existing.getSummary(), existing.getDescription(), existing.getLocation(),
					newStart, newEnd, allDay);
			return ResponseEntity.ok(Map.of(
					"status", "OK",
					"eventId", Objects.requireNonNull(updated.getId()).toString(),
					"start", updated.getStartTime().toString(),
					"end", updated.getEndTime().toString()));
		} catch (Exception ex) {
			return ResponseEntity.badRequest().body(Map.of(
					"status", "ERROR",
					"message", ex.getMessage() != null ? ex.getMessage() : "Move failed"));
		}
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

	@PostMapping("/calendar/tasks/{id}/update")
	public String updateTask(
			@PathVariable UUID id,
			@RequestParam String summary,
			@RequestParam(required = false) @Nullable String description,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate dueDate,
			@RequestParam(defaultValue = "0") int priority,
			@RequestParam(required = false) @Nullable UUID parentTaskId,
			@RequestParam(defaultValue = "OPEN") String taskStatus,
			RedirectAttributes redirectAttributes) {
		try {
			CalDavTask updated = syncService.updateTask(id, summary, description, dueDate, priority, parentTaskId);
			redirectAttributes.addFlashAttribute("successMessage",
					"Updated task '" + updated.getSummary() + "' on Nextcloud.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to update task: " + ex.getMessage());
		}
		redirectAttributes.addAttribute("tab", "TASKS");
		redirectAttributes.addAttribute("taskStatus", taskStatus);
		return "redirect:/calendar";
	}

	@PostMapping("/calendar/tasks/{id}/delete")
	public String deleteTask(
			@PathVariable UUID id,
			@RequestParam(defaultValue = "OPEN") String taskStatus,
			@RequestParam(required = false) @Nullable UUID calendarId,
			RedirectAttributes redirectAttributes) {
		try {
			syncService.deleteTask(id);
			redirectAttributes.addFlashAttribute("successMessage", "Deleted task from Nextcloud.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to delete task: " + ex.getMessage());
		}
		redirectAttributes.addAttribute("tab", "TASKS");
		redirectAttributes.addAttribute("taskStatus", taskStatus);
		if (calendarId != null) {
			redirectAttributes.addAttribute("calendarId", calendarId.toString());
		}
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

	private static @Nullable LocalDate resolveHumanEventDateInWindow(
			HumanEvent he,
			LocalDate fromDate,
			LocalDate toDate) {
		LocalDate base = he.getEventDate();
		if (base == null) {
			return null;
		}
		if (he.getNextOccurrence() != null
				&& !he.getNextOccurrence().isBefore(fromDate)
				&& !he.getNextOccurrence().isAfter(toDate)) {
			return he.getNextOccurrence();
		}
		for (int year = fromDate.getYear(); year <= toDate.getYear(); year++) {
			int day = Math.min(base.getDayOfMonth(), LocalDate.of(year, base.getMonth(), 1).lengthOfMonth());
			LocalDate candidate = LocalDate.of(year, base.getMonth(), day);
			if (!candidate.isBefore(fromDate) && !candidate.isAfter(toDate)) {
				return candidate;
			}
		}
		return null;
	}

	private static OffsetDateTime[] parseFormEventTimes(
			boolean allDay,
			@Nullable String startDateTime,
			@Nullable String endDateTime,
			@Nullable String startDate,
			@Nullable String endDate) {
		ZoneId zone = TimeZoneConfig.getZoneId();
		if (allDay) {
			String rawS = (startDate != null && !startDate.isBlank()) ? startDate : startDateTime;
			if (rawS == null || rawS.isBlank()) {
				throw new IllegalArgumentException("Start date is required.");
			}
			LocalDate sd = LocalDate.parse(rawS.trim().substring(0, 10));
			String rawE = (endDate != null && !endDate.isBlank()) ? endDate : endDateTime;
			LocalDate ed = (rawE != null && !rawE.isBlank())
					? LocalDate.parse(rawE.trim().substring(0, 10))
					: sd.plusDays(1);
			if (!ed.isAfter(sd)) {
				ed = sd.plusDays(1);
			}
			return new OffsetDateTime[] {
					sd.atStartOfDay(zone).toOffsetDateTime(),
					ed.atStartOfDay(zone).toOffsetDateTime()
			};
		}
		if (startDateTime == null || startDateTime.isBlank()) {
			throw new IllegalArgumentException("Start date & time is required.");
		}
		OffsetDateTime s = LocalDateTime.parse(startDateTime.trim()).atZone(zone).toOffsetDateTime();
		OffsetDateTime e = (endDateTime != null && !endDateTime.isBlank())
				? LocalDateTime.parse(endDateTime.trim()).atZone(zone).toOffsetDateTime()
				: s.plusHours(1);
		if (e.isBefore(s)) {
			e = s.plusHours(1);
		}
		return new OffsetDateTime[] { s, e };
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
