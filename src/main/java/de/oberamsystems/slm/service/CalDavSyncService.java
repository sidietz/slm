package de.oberamsystems.slm.service;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.config.CalDavProperties;
import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.CalDavCalendar;
import de.oberamsystems.slm.model.CalDavCalendarRepository;
import de.oberamsystems.slm.model.CalDavEvent;
import de.oberamsystems.slm.model.CalDavEventRepository;
import de.oberamsystems.slm.model.CalDavTask;
import de.oberamsystems.slm.model.CalDavTaskRepository;
import de.oberamsystems.slm.service.CalDavClient.DiscoveredCalendar;
import de.oberamsystems.slm.service.CalDavClient.PutResult;
import de.oberamsystems.slm.service.CalDavClient.RemoteCalendarObject;
import de.oberamsystems.slm.service.CalDavIcalService.ExpandedOccurrence;
import de.oberamsystems.slm.service.CalDavIcalService.ParsedEvent;
import de.oberamsystems.slm.service.CalDavIcalService.ParsedTask;

@Service
public class CalDavSyncService {

	private static final Logger log = LoggerFactory.getLogger(CalDavSyncService.class);

	public record SyncSummary(
			int calendarsDiscovered,
			int calendarsSynced,
			int calendarsSkippedUnchanged,
			int eventsUpserted,
			int tasksUpserted,
			int itemsDeleted,
			List<String> errors) {
	}

	public record CalendarEventView(
			UUID eventId,
			UUID calendarId,
			String calendarName,
			String color,
			String uid,
			String summary,
			@Nullable String description,
			@Nullable String location,
			OffsetDateTime startTime,
			OffsetDateTime endTime,
			boolean allDay,
			boolean recurring,
			@Nullable String rrule,
			@Nullable String status,
			@Nullable String categories) {
	}

	public record TaskGroup(
			CalDavTask task,
			List<CalDavTask> subtasks,
			int totalSubtasks,
			int completedSubtasks) {
	}

	private final CalDavProperties properties;
	private final CalDavClient client;
	private final CalDavIcalService icalService;
	private final CalDavCalendarRepository calendarRepo;
	private final CalDavEventRepository eventRepo;
	private final CalDavTaskRepository taskRepo;

	public CalDavSyncService(
			CalDavProperties properties,
			CalDavClient client,
			CalDavIcalService icalService,
			CalDavCalendarRepository calendarRepo,
			CalDavEventRepository eventRepo,
			CalDavTaskRepository taskRepo) {
		this.properties = properties;
		this.client = client;
		this.icalService = icalService;
		this.calendarRepo = calendarRepo;
		this.eventRepo = eventRepo;
		this.taskRepo = taskRepo;
	}

	@Scheduled(fixedDelayString = "${slm.caldav.sync-interval-ms:900000}", initialDelay = 30000)
	public void scheduledSync() {
		if (!properties.isConfigured()) {
			return;
		}
		try {
			SyncSummary summary = syncAll(false);
			log.info("Scheduled CalDAV sync complete: {} discovered, {} synced ({} skipped), {} events, {} tasks, {} deleted",
					summary.calendarsDiscovered(), summary.calendarsSynced(), summary.calendarsSkippedUnchanged(),
					summary.eventsUpserted(), summary.tasksUpserted(), summary.itemsDeleted());
		} catch (Exception ex) {
			log.warn("Scheduled CalDAV sync failed: {}", ex.getMessage());
		}
	}

	@Transactional
	public SyncSummary syncAll(boolean forceFull) {
		if (!properties.isConfigured()) {
			throw new IllegalStateException(
					"Nextcloud CalDAV is not configured. Set SLM_CALDAV_ENABLED=true, SLM_CALDAV_BASE_URL, SLM_CALDAV_USERNAME, and SLM_CALDAV_PASSWORD.");
		}

		List<DiscoveredCalendar> discovered = client.discoverCalendars();
		int calendarsSynced = 0;
		int calendarsSkipped = 0;
		int eventsUpserted = 0;
		int tasksUpserted = 0;
		int itemsDeleted = 0;
		List<String> errors = new ArrayList<>();

		for (DiscoveredCalendar dc : discovered) {
			CalDavCalendar cal = calendarRepo.findByHref(dc.href()).orElseGet(() -> {
				CalDavCalendar c = new CalDavCalendar();
				c.setHref(dc.href());
				c.setEnabled(true);
				return c;
			});

			String previousCtag = cal.getCtag();
			cal.setDisplayName(dc.displayName());
			cal.setColor(dc.color());
			cal.setSupportsEvents(dc.supportsEvents());
			cal.setSupportsTasks(dc.supportsTasks());
			cal = calendarRepo.save(cal);

			if (!cal.isEnabled()) {
				continue;
			}

			boolean ctagUnchanged = !forceFull
					&& previousCtag != null && !previousCtag.isBlank()
					&& previousCtag.equals(dc.ctag());
			if (ctagUnchanged) {
				cal.setLastSyncedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
				cal.setLastSyncError(null);
				calendarRepo.save(cal);
				calendarsSkipped++;
				continue;
			}

			try {
				UUID calId = Objects.requireNonNull(cal.getId());
				if (cal.isSupportsEvents()) {
					int[] counts = syncEventsForCalendar(cal, calId, forceFull);
					eventsUpserted += counts[0];
					itemsDeleted += counts[1];
				}
				if (cal.isSupportsTasks()) {
					int[] counts = syncTasksForCalendar(cal, calId, forceFull);
					tasksUpserted += counts[0];
					itemsDeleted += counts[1];
				}
				cal.setCtag(dc.ctag());
				cal.setLastSyncedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
				cal.setLastSyncError(null);
				calendarRepo.save(cal);
				calendarsSynced++;
			} catch (Exception ex) {
				String msg = cal.getDisplayName() + ": " + ex.getMessage();
				log.warn("CalDAV sync error for calendar '{}': {}", cal.getDisplayName(), ex.getMessage());
				cal.setLastSyncError(ex.getMessage());
				calendarRepo.save(cal);
				errors.add(msg);
			}
		}

		return new SyncSummary(
				discovered.size(),
				calendarsSynced,
				calendarsSkipped,
				eventsUpserted,
				tasksUpserted,
				itemsDeleted,
				errors);
	}

	private int[] syncEventsForCalendar(CalDavCalendar cal, UUID calId, boolean forceFull) {
		List<RemoteCalendarObject> remotes = client.fetchCalendarObjects(cal.getHref(), "VEVENT");
		Map<String, CalDavEvent> existingByHref = new HashMap<>();
		for (CalDavEvent existing : eventRepo.findByCalendarId(calId)) {
			existingByHref.put(existing.getHref(), existing);
		}

		Set<String> seenHrefs = new HashSet<>();
		int upserted = 0;

		for (RemoteCalendarObject remote : remotes) {
			seenHrefs.add(remote.href());
			CalDavEvent existing = existingByHref.get(remote.href());
			if (!forceFull && existing != null && remote.etag() != null
					&& remote.etag().equals(existing.getEtag())) {
				continue;
			}

			var parsedOpt = icalService.parseEvent(remote.rawIcal());
			if (parsedOpt.isEmpty()) {
				continue;
			}
			ParsedEvent parsed = parsedOpt.get();
			CalDavEvent target = existing != null ? existing : new CalDavEvent();
			target.setCalendar(cal);
			target.setHref(remote.href());
			target.setUid(parsed.uid().isBlank() ? remote.href() : parsed.uid());
			target.setEtag(remote.etag());
			target.setSummary(parsed.summary());
			target.setDescription(parsed.description());
			target.setLocation(parsed.location());
			target.setStartTime(parsed.startTime());
			target.setEndTime(parsed.endTime());
			target.setAllDay(parsed.allDay());
			target.setRrule(parsed.rrule());
			target.setStatus(parsed.status());
			target.setCategories(parsed.categories());
			target.setRawIcal(remote.rawIcal());
			eventRepo.save(target);
			upserted++;
		}

		int deleted = 0;
		for (CalDavEvent existing : existingByHref.values()) {
			if (!seenHrefs.contains(existing.getHref())) {
				eventRepo.delete(existing);
				deleted++;
			}
		}
		return new int[] { upserted, deleted };
	}

	private int[] syncTasksForCalendar(CalDavCalendar cal, UUID calId, boolean forceFull) {
		List<RemoteCalendarObject> remotes = client.fetchCalendarObjects(cal.getHref(), "VTODO");
		Map<String, CalDavTask> existingByHref = new HashMap<>();
		for (CalDavTask existing : taskRepo.findByCalendarId(calId)) {
			existingByHref.put(existing.getHref(), existing);
		}

		Set<String> seenHrefs = new HashSet<>();
		int upserted = 0;

		for (RemoteCalendarObject remote : remotes) {
			seenHrefs.add(remote.href());
			CalDavTask existing = existingByHref.get(remote.href());
			if (!forceFull && existing != null && remote.etag() != null
					&& remote.etag().equals(existing.getEtag())) {
				continue;
			}

			var parsedOpt = icalService.parseTask(remote.rawIcal());
			if (parsedOpt.isEmpty()) {
				continue;
			}
			ParsedTask parsed = parsedOpt.get();
			CalDavTask target = existing != null ? existing : new CalDavTask();
			target.setCalendar(cal);
			target.setHref(remote.href());
			target.setUid(parsed.uid().isBlank() ? remote.href() : parsed.uid());
			target.setEtag(remote.etag());
			target.setSummary(parsed.summary());
			target.setDescription(parsed.description());
			target.setStatus(parsed.status());
			target.setPriority(parsed.priority());
			target.setPercentComplete(parsed.percentComplete());
			target.setDueDate(parsed.dueDate());
			target.setStartDate(parsed.startDate());
			target.setCompletedAt(parsed.completedAt());
			target.setCategories(parsed.categories());
			target.setParentUid(parsed.parentUid());
			target.setRawIcal(remote.rawIcal());
			taskRepo.save(target);
			upserted++;
		}

		int deleted = 0;
		for (CalDavTask existing : existingByHref.values()) {
			if (!seenHrefs.contains(existing.getHref())) {
				taskRepo.delete(existing);
				deleted++;
			}
		}
		return new int[] { upserted, deleted };
	}

	@Transactional
	public CalDavTask createTask(
			UUID calendarId,
			String summary,
			@Nullable String description,
			@Nullable LocalDate dueDate,
			int priority) {
		return createTask(calendarId, summary, description, dueDate, priority, null);
	}

	@Transactional
	public CalDavTask createTask(
			UUID calendarId,
			String summary,
			@Nullable String description,
			@Nullable LocalDate dueDate,
			int priority,
			@Nullable UUID parentTaskId) {
		if (!properties.isConfigured()) {
			throw new IllegalStateException("Nextcloud CalDAV is not configured.");
		}
		String cleanSummary = summary != null ? summary.trim() : "";
		if (cleanSummary.isEmpty()) {
			throw new IllegalArgumentException("Task summary is required.");
		}

		CalDavCalendar cal;
		String parentUid = null;
		if (parentTaskId != null) {
			CalDavTask parentTask = taskRepo.findById(parentTaskId)
					.orElseThrow(() -> new IllegalArgumentException("Parent task not found: " + parentTaskId));
			if (parentTask.getParentUid() != null && !parentTask.getParentUid().isBlank()) {
				throw new IllegalArgumentException(
						"Subtasks can only be 1 level deep (cannot add a subtask under '" + parentTask.getSummary() + "').");
			}
			// Subtasks must live in the same Nextcloud task list as their parent
			cal = parentTask.getCalendar();
			parentUid = parentTask.getUid();
		} else {
			cal = calendarRepo.findById(calendarId)
					.orElseThrow(() -> new IllegalArgumentException("Task calendar not found: " + calendarId));
		}

		if (!cal.isSupportsTasks()) {
			throw new IllegalArgumentException("Calendar '" + cal.getDisplayName() + "' does not support VTODO tasks.");
		}

		String uid = UUID.randomUUID().toString();
		String objectHref = (cal.getHref().endsWith("/") ? cal.getHref() : cal.getHref() + "/") + uid + ".ics";
		String rawIcal = icalService.buildNewTaskIcal(uid, cleanSummary, description, dueDate, priority, parentUid);

		PutResult putResult = client.putCalendarObject(objectHref, rawIcal, null, true);

		CalDavTask task = new CalDavTask();
		task.setCalendar(cal);
		task.setUid(uid);
		task.setHref(objectHref);
		task.setEtag(putResult.etag());
		task.setSummary(cleanSummary);
		task.setDescription(description != null && !description.isBlank() ? description.trim() : null);
		task.setStatus("NEEDS-ACTION");
		task.setPriority((short) Math.max(0, Math.min(9, priority)));
		task.setPercentComplete((short) 0);
		task.setParentUid(parentUid);
		if (dueDate != null) {
			task.setDueDate(dueDate.atStartOfDay(TimeZoneConfig.getZoneId()).toOffsetDateTime());
		}
		task.setRawIcal(rawIcal);
		// Invalidate CTag so next scheduled sync reconciles server-assigned ETag/properties
		cal.setCtag(null);
		calendarRepo.save(cal);
		return taskRepo.save(task);
	}

	@Transactional
	public CalDavTask toggleTaskCompleted(UUID taskId) {
		if (!properties.isConfigured()) {
			throw new IllegalStateException("Nextcloud CalDAV is not configured.");
		}
		CalDavTask task = taskRepo.findById(taskId)
				.orElseThrow(() -> new IllegalArgumentException("CalDAV task not found: " + taskId));
		boolean markCompleted = !task.isCompleted();

		LocalDate fallbackDue = task.getDueDate() != null
				? task.getDueDate().atZoneSameInstant(TimeZoneConfig.getZoneId()).toLocalDate()
				: null;

		String updatedIcal = icalService.updateTaskCompletionInIcal(
				task.getRawIcal(),
				task.getUid(),
				task.getSummary(),
				task.getDescription(),
				fallbackDue,
				task.getPriority(),
				markCompleted);

		PutResult result = client.putCalendarObject(task.getHref(), updatedIcal, task.getEtag(), false);
		if (result.statusCode() == 412) {
			// ETag changed remotely: retry without If-Match so user toggle succeeds cleanly
			result = client.putCalendarObject(task.getHref(), updatedIcal, null, false);
		}

		task.setRawIcal(updatedIcal);
		task.setEtag(result.etag());
		if (markCompleted) {
			task.setStatus("COMPLETED");
			task.setPercentComplete((short) 100);
			task.setCompletedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
		} else {
			task.setStatus("NEEDS-ACTION");
			task.setPercentComplete((short) 0);
			task.setCompletedAt(null);
		}
		CalDavCalendar cal = task.getCalendar();
		cal.setCtag(null);
		calendarRepo.save(cal);
		return taskRepo.save(task);
	}

	@Transactional
	public CalDavEvent createEvent(
			UUID calendarId,
			String summary,
			@Nullable String description,
			@Nullable String location,
			OffsetDateTime startTime,
			OffsetDateTime endTime,
			boolean allDay) {
		assertCalendarWritable();
		String cleanSummary = summary != null ? summary.trim() : "";
		if (cleanSummary.isEmpty()) {
			throw new IllegalArgumentException("Event summary is required.");
		}
		CalDavCalendar cal = calendarRepo.findById(calendarId)
				.orElseThrow(() -> new IllegalArgumentException("Calendar not found: " + calendarId));
		if (!cal.isSupportsEvents()) {
			throw new IllegalArgumentException("Calendar '" + cal.getDisplayName() + "' does not support VEVENT events.");
		}

		OffsetDateTime normalizedEnd = normalizeEventEnd(startTime, endTime, allDay);
		String uid = UUID.randomUUID().toString();
		String objectHref = (cal.getHref().endsWith("/") ? cal.getHref() : cal.getHref() + "/") + uid + ".ics";
		String rawIcal = icalService.buildNewEventIcal(
				uid, cleanSummary, description, location, startTime, normalizedEnd, allDay);

		PutResult putResult = client.putCalendarObject(objectHref, rawIcal, null, true);

		CalDavEvent ev = new CalDavEvent();
		ev.setCalendar(cal);
		ev.setUid(uid);
		ev.setHref(objectHref);
		ev.setEtag(putResult.etag());
		ev.setSummary(cleanSummary);
		ev.setDescription(trimToNull(description));
		ev.setLocation(trimToNull(location));
		ev.setStartTime(startTime);
		ev.setEndTime(normalizedEnd);
		ev.setAllDay(allDay);
		ev.setRawIcal(rawIcal);

		cal.setCtag(null);
		calendarRepo.save(cal);
		return eventRepo.save(ev);
	}

	@Transactional
	public CalDavEvent updateEvent(
			UUID eventId,
			String summary,
			@Nullable String description,
			@Nullable String location,
			OffsetDateTime startTime,
			OffsetDateTime endTime,
			boolean allDay) {
		assertCalendarWritable();
		String cleanSummary = summary != null ? summary.trim() : "";
		if (cleanSummary.isEmpty()) {
			throw new IllegalArgumentException("Event summary is required.");
		}
		CalDavEvent ev = eventRepo.findById(eventId)
				.orElseThrow(() -> new IllegalArgumentException("CalDAV event not found: " + eventId));

		OffsetDateTime normalizedEnd = normalizeEventEnd(startTime, endTime, allDay);
		String updatedIcal = icalService.updateEventInIcal(
				ev.getRawIcal(), ev.getUid(), cleanSummary, description, location, startTime, normalizedEnd, allDay);

		PutResult result = client.putCalendarObject(ev.getHref(), updatedIcal, ev.getEtag(), false);
		if (result.statusCode() == 412) {
			result = client.putCalendarObject(ev.getHref(), updatedIcal, null, false);
		}

		ev.setSummary(cleanSummary);
		ev.setDescription(trimToNull(description));
		ev.setLocation(trimToNull(location));
		ev.setStartTime(startTime);
		ev.setEndTime(normalizedEnd);
		ev.setAllDay(allDay);
		ev.setRawIcal(updatedIcal);
		ev.setEtag(result.etag());

		CalDavCalendar cal = ev.getCalendar();
		cal.setCtag(null);
		calendarRepo.save(cal);
		return eventRepo.save(ev);
	}

	@Transactional
	public void deleteEvent(UUID eventId) {
		assertCalendarWritable();
		CalDavEvent ev = eventRepo.findById(eventId)
				.orElseThrow(() -> new IllegalArgumentException("CalDAV event not found: " + eventId));
		client.deleteCalendarObject(ev.getHref(), ev.getEtag());
		CalDavCalendar cal = ev.getCalendar();
		eventRepo.delete(ev);
		cal.setCtag(null);
		calendarRepo.save(cal);
	}

	private void assertCalendarWritable() {
		if (!properties.isConfigured()) {
			throw new IllegalStateException("Nextcloud CalDAV is not configured.");
		}
		if (properties.isCalendarReadOnly()) {
			throw new IllegalStateException(
					"Nextcloud calendar events are read-only (slm.caldav.calendar-read-only=true).");
		}
	}

	@Transactional
	public CalDavTask updateTask(
			UUID taskId,
			String summary,
			@Nullable String description,
			@Nullable LocalDate dueDate,
			int priority,
			@Nullable UUID parentTaskId) {
		if (!properties.isConfigured()) {
			throw new IllegalStateException("Nextcloud CalDAV is not configured.");
		}
		String cleanSummary = summary != null ? summary.trim() : "";
		if (cleanSummary.isEmpty()) {
			throw new IllegalArgumentException("Task summary is required.");
		}
		CalDavTask task = taskRepo.findById(taskId)
				.orElseThrow(() -> new IllegalArgumentException("CalDAV task not found: " + taskId));

		@Nullable String newParentUid = null;
		if (parentTaskId != null) {
			if (parentTaskId.equals(taskId)) {
				throw new IllegalArgumentException("A task cannot be its own parent.");
			}
			CalDavTask parentTask = taskRepo.findById(parentTaskId)
					.orElseThrow(() -> new IllegalArgumentException("Parent task not found: " + parentTaskId));
			if (parentTask.getParentUid() != null && !parentTask.getParentUid().isBlank()) {
				throw new IllegalArgumentException(
						"Subtasks can only be 1 level deep (cannot nest under '" + parentTask.getSummary() + "').");
			}
			if (!Objects.equals(parentTask.getCalendar().getId(), task.getCalendar().getId())) {
				throw new IllegalArgumentException("Parent task must belong to the same Nextcloud task list.");
			}
			boolean hasChildren = taskRepo.findByCalendarId(Objects.requireNonNull(task.getCalendar().getId())).stream()
					.anyMatch(other -> task.getUid().equals(other.getParentUid()));
			if (hasChildren) {
				throw new IllegalArgumentException(
						"Cannot convert '" + task.getSummary() + "' into a subtask while it has subtasks of its own.");
			}
			newParentUid = parentTask.getUid();
		}

		String updatedIcal = icalService.updateTaskDetailsInIcal(
				task.getRawIcal(), task.getUid(), cleanSummary, description, dueDate, priority, newParentUid);

		PutResult result = client.putCalendarObject(task.getHref(), updatedIcal, task.getEtag(), false);
		if (result.statusCode() == 412) {
			result = client.putCalendarObject(task.getHref(), updatedIcal, null, false);
		}

		task.setSummary(cleanSummary);
		task.setDescription(trimToNull(description));
		task.setPriority((short) Math.max(0, Math.min(9, priority)));
		task.setParentUid(newParentUid);
		task.setDueDate(dueDate != null ? dueDate.atStartOfDay(TimeZoneConfig.getZoneId()).toOffsetDateTime() : null);
		task.setRawIcal(updatedIcal);
		task.setEtag(result.etag());

		CalDavCalendar cal = task.getCalendar();
		cal.setCtag(null);
		calendarRepo.save(cal);
		return taskRepo.save(task);
	}

	@Transactional
	public void deleteTask(UUID taskId) {
		if (!properties.isConfigured()) {
			throw new IllegalStateException("Nextcloud CalDAV is not configured.");
		}
		CalDavTask task = taskRepo.findById(taskId)
				.orElseThrow(() -> new IllegalArgumentException("CalDAV task not found: " + taskId));
		client.deleteCalendarObject(task.getHref(), task.getEtag());
		CalDavCalendar cal = task.getCalendar();
		taskRepo.delete(task);
		cal.setCtag(null);
		calendarRepo.save(cal);
	}

	private static OffsetDateTime normalizeEventEnd(OffsetDateTime startTime, OffsetDateTime endTime, boolean allDay) {
		if (allDay) {
			LocalDate s = startTime.atZoneSameInstant(TimeZoneConfig.getZoneId()).toLocalDate();
			LocalDate e = endTime.atZoneSameInstant(TimeZoneConfig.getZoneId()).toLocalDate();
			if (!e.isAfter(s)) {
				return s.plusDays(1).atStartOfDay(TimeZoneConfig.getZoneId()).toOffsetDateTime();
			}
			return e.atStartOfDay(TimeZoneConfig.getZoneId()).toOffsetDateTime();
		}
		return endTime.isBefore(startTime) ? startTime.plusHours(1) : endTime;
	}

	private static @Nullable String trimToNull(@Nullable String value) {
		if (value == null) {
			return null;
		}
		String t = value.trim();
		return t.isEmpty() ? null : t;
	}

	@Transactional
	public CalDavCalendar toggleCalendarEnabled(UUID calendarId) {
		CalDavCalendar cal = calendarRepo.findById(calendarId)
				.orElseThrow(() -> new IllegalArgumentException("Calendar not found: " + calendarId));
		cal.setEnabled(!cal.isEnabled());
		return calendarRepo.save(cal);
	}

	public List<CalendarEventView> getExpandedEvents(
			OffsetDateTime from,
			OffsetDateTime to,
			@Nullable UUID calendarId) {
		List<CalendarEventView> views = new ArrayList<>();

		for (CalDavEvent ev : eventRepo.findNonRecurringInRange(from, to)) {
			if (calendarId != null && !calendarId.equals(ev.getCalendar().getId())) {
				continue;
			}
			views.add(toEventView(ev, ev.getStartTime(), ev.getEndTime(), false));
		}

		for (CalDavEvent ev : eventRepo.findRecurringUpTo(to)) {
			if (calendarId != null && !calendarId.equals(ev.getCalendar().getId())) {
				continue;
			}
			if (ev.getRawIcal() != null && !ev.getRawIcal().isBlank()) {
				List<ExpandedOccurrence> occurrences = icalService.expandEventOccurrences(ev.getRawIcal(), from, to);
				for (ExpandedOccurrence occ : occurrences) {
					views.add(toEventView(ev, occ.startTime(), occ.endTime(), true, occ));
				}
			} else if (!ev.getEndTime().isBefore(from) && !ev.getStartTime().isAfter(to)) {
				views.add(toEventView(ev, ev.getStartTime(), ev.getEndTime(), true));
			}
		}

		views.sort(Comparator.comparing(CalendarEventView::startTime)
				.thenComparing(CalendarEventView::summary, String.CASE_INSENSITIVE_ORDER));
		return views;
	}

	public List<CalDavTask> listTasks(
			@Nullable UUID calendarId,
			@Nullable String statusFilter,
			@Nullable String search) {
		String normalizedStatus = (statusFilter != null && !statusFilter.isBlank())
				? statusFilter.trim().toUpperCase(Locale.ROOT)
				: "OPEN";
		String needle = (search != null && !search.isBlank()) ? search.trim().toLowerCase(Locale.ROOT) : null;

		return taskRepo.findAllFromEnabledCalendarsOrdered().stream()
				.filter(t -> calendarId == null || calendarId.equals(t.getCalendar().getId()))
				.filter(t -> matchesStatus(t, normalizedStatus))
				.filter(t -> matchesSearch(t, needle))
				.toList();
	}

	/**
	 * Groups tasks into a flat 0- or 1-level hierarchy (top-level tasks with direct subtasks underneath).
	 * Any external 2+ level ancestor chain is flattened under its root top-level task, and orphan subtasks
	 * whose parent is absent or excluded by the active status filter are promoted so no matching task is hidden.
	 */
	public List<TaskGroup> listTaskGroups(
			@Nullable UUID calendarId,
			@Nullable String statusFilter,
			@Nullable String search) {
		String normalizedStatus = (statusFilter != null && !statusFilter.isBlank())
				? statusFilter.trim().toUpperCase(Locale.ROOT)
				: "OPEN";
		String needle = (search != null && !search.isBlank()) ? search.trim().toLowerCase(Locale.ROOT) : null;

		List<CalDavTask> allInScope = taskRepo.findAllFromEnabledCalendarsOrdered().stream()
				.filter(t -> calendarId == null || calendarId.equals(t.getCalendar().getId()))
				.toList();

		Map<String, CalDavTask> byCalAndUid = new HashMap<>();
		for (CalDavTask t : allInScope) {
			byCalAndUid.put(taskKey(t.getCalendar().getId(), t.getUid()), t);
		}

		// Map each task to its top-level root parent (if it is a subtask in the same calendar)
		Map<UUID, List<CalDavTask>> allSubtasksByRootId = new HashMap<>();
		List<CalDavTask> topLevelTasks = new ArrayList<>();
		Set<UUID> attachedChildIds = new HashSet<>();

		for (CalDavTask t : allInScope) {
			CalDavTask root = resolveRootParent(t, byCalAndUid);
			if (root != null && root.getId() != null && !root.getId().equals(t.getId())) {
				allSubtasksByRootId.computeIfAbsent(root.getId(), k -> new ArrayList<>()).add(t);
				if (t.getId() != null) {
					attachedChildIds.add(t.getId());
				}
			}
		}
		for (CalDavTask t : allInScope) {
			if (t.getId() == null || !attachedChildIds.contains(t.getId())) {
				topLevelTasks.add(t);
			}
		}

		List<TaskGroup> groups = new ArrayList<>();
		for (CalDavTask parent : topLevelTasks) {
			List<CalDavTask> allChildren = parent.getId() != null
					? allSubtasksByRootId.getOrDefault(parent.getId(), List.of())
					: List.of();
			int totalSub = allChildren.size();
			int completedSub = (int) allChildren.stream().filter(CalDavTask::isCompleted).count();

			boolean parentMatchesStatus = matchesStatus(parent, normalizedStatus);
			boolean parentMatchesSearch = matchesSearch(parent, needle);

			List<CalDavTask> visibleChildren = allChildren.stream()
					.filter(c -> matchesStatus(c, normalizedStatus))
					.filter(c -> needle == null || parentMatchesSearch || matchesSearch(c, needle))
					.toList();

			if (parentMatchesStatus && (parentMatchesSearch || !visibleChildren.isEmpty())) {
				groups.add(new TaskGroup(parent, visibleChildren, totalSub, completedSub));
			} else if (!parentMatchesStatus && !visibleChildren.isEmpty()) {
				// Parent excluded by status filter (e.g. completed parent with open subtask): promote matching subtasks
				for (CalDavTask orphanChild : visibleChildren) {
					groups.add(new TaskGroup(orphanChild, List.of(), 0, 0));
				}
			}
		}
		return groups;
	}

	public List<CalDavTask> listTopLevelParentCandidates() {
		return taskRepo.findAllFromEnabledCalendarsOrdered().stream()
				.filter(t -> t.getCalendar().isSupportsTasks())
				.filter(t -> t.getParentUid() == null || t.getParentUid().isBlank())
				.filter(t -> !t.isCompleted() && !"CANCELLED".equalsIgnoreCase(t.getStatus()))
				.toList();
	}

	private static @Nullable CalDavTask resolveRootParent(CalDavTask task, Map<String, CalDavTask> byCalAndUid) {
		String pUid = task.getParentUid();
		if (pUid == null || pUid.isBlank()) {
			return null;
		}
		UUID calId = task.getCalendar().getId();
		CalDavTask current = byCalAndUid.get(taskKey(calId, pUid));
		if (current == null) {
			return null;
		}
		Set<String> visited = new HashSet<>();
		visited.add(task.getUid());
		while (current.getParentUid() != null && !current.getParentUid().isBlank()) {
			if (!visited.add(current.getUid())) {
				break;
			}
			CalDavTask next = byCalAndUid.get(taskKey(calId, current.getParentUid()));
			if (next == null) {
				break;
			}
			current = next;
		}
		return current;
	}

	private static String taskKey(@Nullable UUID calId, String uid) {
		return String.valueOf(calId) + "::" + uid;
	}

	private static boolean matchesStatus(CalDavTask t, String normalizedStatus) {
		return switch (normalizedStatus) {
			case "OPEN" -> !t.isCompleted() && !"CANCELLED".equalsIgnoreCase(t.getStatus());
			case "COMPLETED" -> t.isCompleted();
			default -> true;
		};
	}

	private static boolean matchesSearch(CalDavTask t, @Nullable String needle) {
		if (needle == null) {
			return true;
		}
		return t.getSummary().toLowerCase(Locale.ROOT).contains(needle)
				|| (t.getDescription() != null && t.getDescription().toLowerCase(Locale.ROOT).contains(needle));
	}

	private static CalendarEventView toEventView(
			CalDavEvent ev,
			OffsetDateTime start,
			OffsetDateTime end,
			boolean recurring) {
		return toEventView(ev, start, end, recurring, null);
	}

	private static CalendarEventView toEventView(
			CalDavEvent ev,
			OffsetDateTime start,
			OffsetDateTime end,
			boolean recurring,
			@Nullable ExpandedOccurrence occurrence) {
		CalDavCalendar cal = ev.getCalendar();
		String summary = (occurrence != null && occurrence.summaryOverride() != null)
				? occurrence.summaryOverride()
				: ev.getSummary();
		@Nullable String description = (occurrence != null && occurrence.descriptionOverride() != null)
				? occurrence.descriptionOverride()
				: ev.getDescription();
		@Nullable String location = (occurrence != null && occurrence.locationOverride() != null)
				? occurrence.locationOverride()
				: ev.getLocation();
		@Nullable String status = (occurrence != null && occurrence.statusOverride() != null)
				? occurrence.statusOverride()
				: ev.getStatus();
		return new CalendarEventView(
				Objects.requireNonNull(ev.getId()),
				Objects.requireNonNull(cal.getId()),
				cal.getDisplayName(),
				cal.getEffectiveColor(),
				ev.getUid(),
				summary,
				description,
				location,
				start,
				end,
				ev.isAllDay(),
				recurring,
				ev.getRrule(),
				status,
				ev.getCategories());
	}
}
