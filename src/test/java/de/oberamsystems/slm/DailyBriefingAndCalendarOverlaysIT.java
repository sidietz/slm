package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import de.oberamsystems.slm.config.CalDavProperties;
import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.mcp.McpCalendarTools;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.CalDavCalendar;
import de.oberamsystems.slm.model.CalDavCalendarRepository;
import de.oberamsystems.slm.model.CalDavEvent;
import de.oberamsystems.slm.model.CalDavEventRepository;
import de.oberamsystems.slm.model.CalDavTask;
import de.oberamsystems.slm.model.CalDavTaskRepository;
import de.oberamsystems.slm.model.Course;
import de.oberamsystems.slm.model.CourseRepository;
import de.oberamsystems.slm.model.EventType;
import de.oberamsystems.slm.model.Habit;
import de.oberamsystems.slm.model.HabitEntry;
import de.oberamsystems.slm.model.HabitEntryRepository;
import de.oberamsystems.slm.model.HabitRepository;
import de.oberamsystems.slm.model.Human;
import de.oberamsystems.slm.model.HumanEvent;
import de.oberamsystems.slm.model.HumanEventRepository;
import de.oberamsystems.slm.model.HumanRepository;
import de.oberamsystems.slm.model.ScheduleFrequency;
import de.oberamsystems.slm.service.AccountingBookService;
import de.oberamsystems.slm.service.AccountingCsvService;
import de.oberamsystems.slm.service.AccountingScheduledService;
import de.oberamsystems.slm.service.AccountingTemplateService;
import de.oberamsystems.slm.service.AccountingTemplateService.TemplateLineInput;
import de.oberamsystems.slm.service.CalDavClient;
import de.oberamsystems.slm.service.CalDavClient.PutResult;
import de.oberamsystems.slm.service.CalDavSyncService;
import de.oberamsystems.slm.service.DailyBriefingService;
import de.oberamsystems.slm.service.DailyBriefingService.DailyBriefing;

@Transactional
public class DailyBriefingAndCalendarOverlaysIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private CalDavProperties calDavProperties;

	@MockitoBean
	private CalDavClient calDavClient;

	@Autowired
	private CalDavCalendarRepository calendarRepo;

	@Autowired
	private CalDavEventRepository eventRepo;

	@Autowired
	private CalDavTaskRepository taskRepo;

	@Autowired
	private CalDavSyncService calDavSyncService;

	@Autowired
	private DailyBriefingService dailyBriefingService;

	@Autowired
	private HumanRepository humanRepo;

	@Autowired
	private HumanEventRepository humanEventRepo;

	@Autowired
	private CourseRepository courseRepo;

	@Autowired
	private HabitRepository habitRepo;

	@Autowired
	private HabitEntryRepository habitEntryRepo;

	@Autowired
	private AccountingCsvService accountingCsvService;

	@Autowired
	private AccountingBookService bookService;

	@Autowired
	private AccountingAccountRepository accountRepo;

	@Autowired
	private AccountingTemplateService templateService;

	@Autowired
	private AccountingScheduledService scheduledService;

	@Autowired
	private TemplateEngine templateEngine;

	@Autowired
	private McpCalendarTools mcpCalendarTools;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = webAppContextSetup(context).apply(springSecurity()).build();
		calDavProperties.setEnabled(true);
		calDavProperties.setBaseUrl("http://nextcloud.local/remote.php/dav");
		calDavProperties.setUsername("simon");
		calDavProperties.setPassword("app-secret");
		calDavProperties.setCalendarReadOnly(true);

		when(calDavClient.putCalendarObject(anyString(), anyString(), any(), anyBoolean()))
				.thenReturn(new PutResult(201, "etag-new"));
		when(calDavClient.deleteCalendarObject(anyString(), any()))
				.thenReturn(204);
	}

	@Test
	void dailyBriefingAggregatesAllDomainsRendersIndexAndMailTemplate() throws Exception {
		ZoneId zone = TimeZoneConfig.getZoneId();
		LocalDate today = LocalDate.now(zone);
		OffsetDateTime todayNoon = today.atTime(12, 0).atZone(zone).toOffsetDateTime();

		// Seed Nextcloud calendar, today's event, overdue task, due-today task
		CalDavCalendar cal = new CalDavCalendar();
		cal.setHref("/remote.php/dav/calendars/simon/personal/");
		cal.setDisplayName("Personal");
		cal.setColor("#6366f1");
		cal.setSupportsEvents(true);
		cal.setSupportsTasks(true);
		cal.setEnabled(true);
		cal = calendarRepo.saveAndFlush(cal);

		CalDavEvent ev = new CalDavEvent();
		ev.setCalendar(cal);
		ev.setUid("today-meeting-1");
		ev.setHref(cal.getHref() + "today-meeting-1.ics");
		ev.setSummary("Standup Sync");
		ev.setStartTime(todayNoon);
		ev.setEndTime(todayNoon.plusHours(1));
		eventRepo.saveAndFlush(ev);

		CalDavTask overdue = new CalDavTask();
		overdue.setCalendar(cal);
		overdue.setUid("task-overdue-1");
		overdue.setHref(cal.getHref() + "task-overdue-1.ics");
		overdue.setSummary("Pay Electricity Bill");
		overdue.setStatus("NEEDS-ACTION");
		overdue.setDueDate(today.minusDays(2).atStartOfDay(zone).toOffsetDateTime());
		taskRepo.saveAndFlush(overdue);

		CalDavTask dueToday = new CalDavTask();
		dueToday.setCalendar(cal);
		dueToday.setUid("task-today-1");
		dueToday.setHref(cal.getHref() + "task-today-1.ics");
		dueToday.setSummary("Call Dentist");
		dueToday.setStatus("NEEDS-ACTION");
		dueToday.setDueDate(today.atStartOfDay(zone).toOffsetDateTime());
		taskRepo.saveAndFlush(dueToday);

		// Seed upcoming HumanEvent milestone, Course exam, and Habits (1 done, 1 pending)
		Human h = new Human();
		h.setFirstname("Ada");
		h.setLastname("Lovelace");
		h = humanRepo.saveAndFlush(h);

		HumanEvent he = new HumanEvent();
		he.setHuman(h);
		he.setTitle("Ada's Birthday");
		he.setEventType(EventType.BIRTHDAY);
		he.setEventDate(today.plusDays(2));
		humanEventRepo.saveAndFlush(he);

		Course course = new Course("Distributed Systems", "CS-401", "WS 2026/27", new BigDecimal("6.0"), null);
		course.setExamDate(todayNoon.plusDays(5));
		course.setExamLocation("Audimax");
		courseRepo.saveAndFlush(course);

		Habit doneHabit = habitRepo.saveAndFlush(new Habit(null, "Morning Run"));
		Habit pendingHabit = habitRepo.saveAndFlush(new Habit(null, "Read 20 Pages"));
		habitEntryRepo.saveAndFlush(new HabitEntry(null, doneHabit, todayNoon));

		// Seed due scheduled accounting bill
		accountingCsvService.seedGermanStandardChartOfAccounts();
		AccountingBook book = bookService.getOrCreateDefaultBook();
		UUID bookId = Objects.requireNonNull(book.getId());
		AccountingAccount giro = accountRepo.findByBookIdAndFullNameIgnoreCase(bookId, "Aktiva:Barvermögen:Girokonto").orElseThrow();
		AccountingAccount rent = accountRepo.findByBookIdAndFullNameIgnoreCase(bookId, "Aufwendungen:Wohnen:Miete").orElseThrow();
		var tpl = templateService.createTemplate(book, "Monthly Rent", "Rent", null, List.of(
				new TemplateLineInput(Objects.requireNonNull(rent.getId()), null, new BigDecimal("750.00"), "Rent"),
				new TemplateLineInput(Objects.requireNonNull(giro.getId()), null, new BigDecimal("-750.00"), null)));
		scheduledService.createSchedule("Rent Bill", Objects.requireNonNull(tpl.getId()), null,
				ScheduleFrequency.MONTHLY, today, null, null, false);

		// 1. Verify DailyBriefingService aggregation
		DailyBriefing briefing = dailyBriefingService.buildForDate(today, 1);
		assertTrue(briefing.hasActionableItems());
		assertEquals(1, briefing.todayCalDavEvents().size());
		assertEquals(1, briefing.overdueTasks().size());
		assertEquals(1, briefing.dueTodayTasks().size());
		assertEquals(1, briefing.upcomingExams().size());
		assertEquals(1, briefing.dueBills().size());
		assertEquals(1, briefing.habitsCompletedTodayCount());
		assertEquals(1, briefing.habitsPendingToday().size());
		assertEquals(pendingHabit.getName(), briefing.habitsPendingToday().getFirst().getName());

		// 2. Verify mail/briefing.html renders cleanly
		Context mailCtx = new Context();
		mailCtx.setVariable("briefing", briefing);
		String htmlMail = templateEngine.process("mail/briefing.html", mailCtx);
		assertTrue(htmlMail.contains("Standup Sync"));
		assertTrue(htmlMail.contains("Pay Electricity Bill"));
		assertTrue(htmlMail.contains("Distributed Systems"));

		// 3. Verify GET / renders "Today at a Glance" command strip
		mockMvc.perform(get("/"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Today at a Glance")))
				.andExpect(content().string(containsString("Standup Sync")))
				.andExpect(content().string(containsString("Pay Electricity Bill")));

		// 4. Verify MCP getDailyBriefing tool
		Map<String, Object> mcpBrief = mcpCalendarTools.getDailyBriefing(today.toString());
		assertEquals(1, mcpBrief.get("todayEventCount"));
		assertEquals(1, mcpBrief.get("overdueTaskCount"));
		assertEquals(1, mcpBrief.get("dueTodayTaskCount"));
		assertEquals(1, mcpBrief.get("upcomingExams14dCount"));
		assertEquals(1, mcpBrief.get("dueBillsCount"));

		// 5. Verify /calendar/api/events returns native overlays and honors toggle params
		String startIso = today.minusDays(1).atStartOfDay(zone).toOffsetDateTime().toString();
		String endIso = today.plusDays(10).atStartOfDay(zone).toOffsetDateTime().toString();

		mockMvc.perform(get("/calendar/api/events")
						.param("start", startIso)
						.param("end", endIso))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].extendedProps.source", hasItem("CALDAV")))
				.andExpect(jsonPath("$[*].extendedProps.source", hasItem("BIRTHDAY")))
				.andExpect(jsonPath("$[*].extendedProps.source", hasItem("EXAM")))
				.andExpect(jsonPath("$[*].extendedProps.source", hasItem("BILL")));

		mockMvc.perform(get("/calendar/api/events")
						.param("start", startIso)
						.param("end", endIso)
						.param("includeBirthdays", "false")
						.param("includeExams", "false")
						.param("includeBills", "false"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].extendedProps.source", hasItem("CALDAV")))
				.andExpect(jsonPath("$[*].extendedProps.source", not(hasItem("BIRTHDAY"))))
				.andExpect(jsonPath("$[*].extendedProps.source", not(hasItem("EXAM"))))
				.andExpect(jsonPath("$[*].extendedProps.source", not(hasItem("BILL"))));
	}

	@Test
	void calDavCalendarReadOnlyByDefaultBlocksEventWritesWhileKeepingTasksMutable() throws Exception {
		assertTrue(calDavProperties.isCalendarReadOnly());
		assertFalse(calDavProperties.isCalendarWritable());

		ZoneId zone = TimeZoneConfig.getZoneId();
		LocalDate today = LocalDate.now(zone);
		OffsetDateTime todayNoon = today.atTime(12, 0).atZone(zone).toOffsetDateTime();

		CalDavCalendar cal = new CalDavCalendar();
		cal.setHref("/remote.php/dav/calendars/simon/readonly-cal/");
		cal.setDisplayName("Personal RO");
		cal.setColor("#6366f1");
		cal.setSupportsEvents(true);
		cal.setSupportsTasks(true);
		cal.setEnabled(true);
		cal = calendarRepo.saveAndFlush(cal);
		UUID calId = Objects.requireNonNull(cal.getId());

		CalDavEvent ev = new CalDavEvent();
		ev.setCalendar(cal);
		ev.setUid("ro-event-1");
		ev.setHref(cal.getHref() + "ro-event-1.ics");
		ev.setSummary("Immutable Meeting");
		ev.setStartTime(todayNoon);
		ev.setEndTime(todayNoon.plusHours(1));
		ev = eventRepo.saveAndFlush(ev);
		UUID eventId = Objects.requireNonNull(ev.getId());

		// 1. UI renders Events Read-Only indicator and disabled New Event button
		mockMvc.perform(get("/calendar"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Events Read-Only")))
				.andExpect(content().string(containsString("window.slmCalDavCalendarWritable = false")));

		// 2. JSON feed marks CalDAV events as non-editable
		String startIso = today.minusDays(1).atStartOfDay(zone).toOffsetDateTime().toString();
		String endIso = today.plusDays(2).atStartOfDay(zone).toOffsetDateTime().toString();
		mockMvc.perform(get("/calendar/api/events")
						.param("start", startIso)
						.param("end", endIso)
						.param("includeBirthdays", "false")
						.param("includeAppointments", "false")
						.param("includeExams", "false")
						.param("includeBills", "false"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].editable").value(false))
				.andExpect(jsonPath("$[0].extendedProps.editable").value(false));

		// 3. Move API returns 403 Forbidden
		mockMvc.perform(post("/calendar/api/events/" + eventId + "/move")
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"start\":\"2026-12-29T11:00:00+01:00\",\"end\":\"2026-12-29T12:00:00+01:00\",\"allDay\":false}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value("ERROR"));

		// 4. Service & MCP event mutations fail with IllegalStateException and never hit CalDavClient
		assertThrows(IllegalStateException.class, () ->
				mcpCalendarTools.createNextcloudEvent(
						"Blocked", "2026-12-28T09:00", "2026-12-28T10:00", false, "Personal RO", null, null));
		assertThrows(IllegalStateException.class, () ->
				mcpCalendarTools.updateNextcloudEvent(
						eventId.toString(), "Blocked Update", "2026-12-28T09:00", "2026-12-28T10:00", false, null, null));
		assertThrows(IllegalStateException.class, () ->
				mcpCalendarTools.deleteNextcloudEvent(eventId.toString()));

		verify(calDavClient, never()).putCalendarObject(anyString(), anyString(), any(), anyBoolean());
		verify(calDavClient, never()).deleteCalendarObject(anyString(), any());
		assertTrue(eventRepo.existsById(eventId));

		// 5. MCP listCalDavCalendars exposes eventsReadOnly=true
		List<Map<String, Object>> listedCals = mcpCalendarTools.listCalDavCalendars();
		assertTrue(listedCals.stream().anyMatch(m -> "Personal RO".equals(m.get("displayName")) && Boolean.TRUE.equals(m.get("eventsReadOnly"))));

		// 6. VTODO tasks remain completely mutable while calendar events are read-only
		CalDavTask task = calDavSyncService.createTask(calId, "Still Mutable Task", null, today, 1, null);
		CalDavTask toggled = calDavSyncService.toggleTaskCompleted(Objects.requireNonNull(task.getId()));
		assertTrue(toggled.isCompleted());
		CalDavTask edited = calDavSyncService.updateTask(
				Objects.requireNonNull(task.getId()), "Edited While Events RO", "Works!", today.plusDays(1), 5, null);
		assertEquals("Edited While Events RO", edited.getSummary());
		calDavSyncService.deleteTask(Objects.requireNonNull(task.getId()));
		assertFalse(taskRepo.existsById(Objects.requireNonNull(task.getId())));
	}

	@Test
	void calDavEventAndTaskFullWriteBackMoveAndMcpToolsWork() throws Exception {
		calDavProperties.setCalendarReadOnly(false);

		CalDavCalendar cal = new CalDavCalendar();
		cal.setHref("/remote.php/dav/calendars/simon/work/");
		cal.setDisplayName("Work");
		cal.setColor("#0ea5e9");
		cal.setSupportsEvents(true);
		cal.setSupportsTasks(true);
		cal.setEnabled(true);
		cal = calendarRepo.saveAndFlush(cal);
		UUID calId = Objects.requireNonNull(cal.getId());

		// 1. Create event via MCP tool -> update via drag-and-drop move endpoint -> update & delete via MCP
		Map<String, Object> created = mcpCalendarTools.createNextcloudEvent(
				"Sprint Planning", "2026-12-28T09:00", "2026-12-28T10:30", false, "Work", "Room A", "Backlog review");
		assertEquals("SUCCESS", created.get("statusResult"));
		String eventId = String.valueOf(created.get("id"));
		assertNotNull(eventId);

		mockMvc.perform(post("/calendar/api/events/" + eventId + "/move")
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"start\":\"2026-12-29T11:00:00+01:00\",\"end\":\"2026-12-29T12:30:00+01:00\",\"allDay\":false}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("OK"));

		Map<String, Object> updated = mcpCalendarTools.updateNextcloudEvent(
				eventId, "Sprint Planning Moved", "2026-12-29T14:00", "2026-12-29T15:00", false, "Room B", "Updated");
		assertEquals("Sprint Planning Moved", updated.get("summary"));
		assertEquals("Room B", updated.get("location"));

		Map<String, Object> deleted = mcpCalendarTools.deleteNextcloudEvent(eventId);
		assertEquals("DELETED", deleted.get("status"));
		assertFalse(eventRepo.existsById(UUID.fromString(eventId)));

		// 2. Create parent & child tasks -> verify 0/1-level subtask guard on updateTask -> update & delete via MCP
		CalDavTask parent = calDavSyncService.createTask(calId, "Calls", null, null, 1, null);
		CalDavTask child = calDavSyncService.createTask(calId, "Call ABC Nord", null, LocalDate.of(2026, 12, 27), 5, parent.getId());
		CalDavTask anotherTop = calDavSyncService.createTask(calId, "Errands", null, null, 0, null);

		// Cannot turn a parent that has subtasks into a subtask itself
		assertThrows(IllegalArgumentException.class, () ->
				calDavSyncService.updateTask(
						Objects.requireNonNull(parent.getId()), "Calls", null, null, 1, anotherTop.getId()));

		// Reparent child to another top-level task via MCP
		Map<String, Object> updatedTask = mcpCalendarTools.updateNextcloudTask(
				Objects.requireNonNull(child.getId()).toString(),
				"Call ABC Nord (Urgent)",
				"Bring contract number",
				"2026-12-28",
				1,
				Objects.requireNonNull(anotherTop.getId()).toString());
		assertEquals("Call ABC Nord (Urgent)", updatedTask.get("summary"));
		assertEquals(anotherTop.getUid(), updatedTask.get("parentUid"));

		// Delete task via MCP
		Map<String, Object> delTask = mcpCalendarTools.deleteNextcloudTask(Objects.requireNonNull(child.getId()).toString());
		assertEquals("DELETED", delTask.get("status"));
		assertFalse(taskRepo.existsById(Objects.requireNonNull(child.getId())));
	}
}
