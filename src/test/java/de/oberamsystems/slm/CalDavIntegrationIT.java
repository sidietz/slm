package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.sun.net.httpserver.HttpServer;

import de.oberamsystems.slm.config.CalDavProperties;
import de.oberamsystems.slm.mcp.McpCalendarTools;
import de.oberamsystems.slm.model.CalDavCalendar;
import de.oberamsystems.slm.model.CalDavCalendarRepository;
import de.oberamsystems.slm.model.CalDavTask;
import de.oberamsystems.slm.model.CalDavTaskRepository;
import de.oberamsystems.slm.service.CalDavSyncService;

@Transactional
public class CalDavIntegrationIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext webApplicationContext;
	@Autowired
	private CalDavProperties properties;
	@Autowired
	private CalDavSyncService syncService;
	@Autowired
	private CalDavCalendarRepository calendarRepo;
	@Autowired
	private CalDavTaskRepository taskRepo;
	@Autowired
	private McpCalendarTools mcpCalendarTools;

	private MockMvc mockMvc;
	private HttpServer mockServer;
	private boolean origEnabled;
	private String origBaseUrl;
	private String origUser;
	private String origPass;

	@BeforeEach
	void setUp() throws IOException {
		mockMvc = webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
		origEnabled = properties.isEnabled();
		origBaseUrl = properties.getBaseUrl();
		origUser = properties.getUsername();
		origPass = properties.getPassword();
	}

	@AfterEach
	void tearDown() {
		if (mockServer != null) {
			mockServer.stop(0);
		}
		properties.setEnabled(origEnabled);
		properties.setBaseUrl(origBaseUrl);
		properties.setUsername(origUser);
		properties.setPassword(origPass);
	}

	@Test
	void testDiscoverySyncEventsRecurringTwoWayTasksAndMcp() throws Exception {
		AtomicReference<String> currentCtag = new AtomicReference<>("ctag-v1");
		AtomicInteger reportCount = new AtomicInteger(0);
		Map<String, String> storedTasks = new ConcurrentHashMap<>();

		String tomorrowYmd = LocalDate.now().plusDays(1).format(DateTimeFormatter.BASIC_ISO_DATE);
		String eventIcal = """
				BEGIN:VCALENDAR
				VERSION:2.0
				PRODID:-//Nextcloud//EN
				BEGIN:VEVENT
				UID:ev-demo-1@nextcloud
				DTSTAMP:20261224T080000Z
				DTSTART;TZID=Europe/Berlin:%sT100000
				DTEND;TZID=Europe/Berlin:%sT110000
				SUMMARY:Dentist Appointment
				LOCATION:Munich Center
				END:VEVENT
				END:VCALENDAR
				""".formatted(tomorrowYmd, tomorrowYmd);

		storedTasks.put("/remote.php/dav/calendars/simon/personal/task-1.ics", """
				BEGIN:VCALENDAR
				VERSION:2.0
				PRODID:-//Nextcloud//EN
				BEGIN:VTODO
				UID:task-1@nextcloud
				DTSTAMP:20261224T080000Z
				SUMMARY:Prepare Slides
				STATUS:NEEDS-ACTION
				PRIORITY:1
				PERCENT-COMPLETE:0
				END:VTODO
				END:VCALENDAR
				""");

		mockServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		mockServer.createContext("/remote.php/dav/calendars/simon/", exchange -> {
			String method = exchange.getRequestMethod();
			String path = exchange.getRequestURI().getPath();
			String reqBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);

			if ("PROPFIND".equals(method)) {
				String xml = """
						<?xml version="1.0" encoding="utf-8"?>
						<d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:cs="http://calendarserver.org/ns/" xmlns:a="http://apple.com/ns/ical/">
						  <d:response>
						    <d:href>/remote.php/dav/calendars/simon/</d:href>
						    <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat>
						  </d:response>
						  <d:response>
						    <d:href>/remote.php/dav/calendars/simon/personal/</d:href>
						    <d:propstat><d:prop>
						      <d:resourcetype><d:collection/><c:calendar/></d:resourcetype>
						      <d:displayname>Personal</d:displayname>
						      <cs:getctag>%s</cs:getctag>
						      <a:calendar-color>#10b981ff</a:calendar-color>
						      <c:supported-calendar-component-set>
						        <c:comp name="VEVENT"/>
						        <c:comp name="VTODO"/>
						      </c:supported-calendar-component-set>
						    </d:prop></d:propstat>
						  </d:response>
						</d:multistatus>
						""".formatted(currentCtag.get());
				byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().add("Content-Type", "application/xml; charset=utf-8");
				exchange.sendResponseHeaders(207, bytes.length);
				exchange.getResponseBody().write(bytes);
				exchange.close();
				return;
			}

			if ("REPORT".equals(method)) {
				reportCount.incrementAndGet();
				StringBuilder sb = new StringBuilder();
				sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
						.append("<d:multistatus xmlns:d=\"DAV:\" xmlns:c=\"urn:ietf:params:xml:ns:caldav\">");
				if (reqBody.contains("name=\"VEVENT\"")) {
					sb.append("<d:response>")
							.append("<d:href>/remote.php/dav/calendars/simon/personal/ev-1.ics</d:href>")
							.append("<d:propstat><d:prop>")
							.append("<d:getetag>\"etag-ev-1\"</d:getetag>")
							.append("<c:calendar-data><![CDATA[").append(eventIcal).append("]]></c:calendar-data>")
							.append("</d:prop></d:propstat></d:response>");
				} else if (reqBody.contains("name=\"VTODO\"")) {
					for (var entry : storedTasks.entrySet()) {
						sb.append("<d:response>")
								.append("<d:href>").append(entry.getKey()).append("</d:href>")
								.append("<d:propstat><d:prop>")
								.append("<d:getetag>\"etag-").append(entry.getKey().hashCode()).append("\"</d:getetag>")
								.append("<c:calendar-data><![CDATA[").append(entry.getValue()).append("]]></c:calendar-data>")
								.append("</d:prop></d:propstat></d:response>");
					}
				}
				sb.append("</d:multistatus>");
				byte[] bytes = sb.toString().getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().add("Content-Type", "application/xml; charset=utf-8");
				exchange.sendResponseHeaders(207, bytes.length);
				exchange.getResponseBody().write(bytes);
				exchange.close();
				return;
			}

			if ("PUT".equals(method)) {
				storedTasks.put(path, reqBody);
				exchange.getResponseHeaders().add("ETag", "\"etag-put-" + reqBody.hashCode() + "\"");
				exchange.sendResponseHeaders(201, -1);
				exchange.close();
				return;
			}

			exchange.sendResponseHeaders(405, -1);
			exchange.close();
		});
		mockServer.start();

		int port = mockServer.getAddress().getPort();
		properties.setEnabled(true);
		properties.setBaseUrl("http://127.0.0.1:" + port + "/remote.php/dav/calendars/simon/");
		properties.setUsername("simon");
		properties.setPassword("app-password");

		// 1. Sync discovers Personal calendar + pulls event & task
		var firstSync = syncService.syncAll(false);
		assertEquals(1, firstSync.calendarsDiscovered());
		assertEquals(1, firstSync.calendarsSynced());
		assertEquals(1, firstSync.eventsUpserted());
		assertEquals(1, firstSync.tasksUpserted());
		assertTrue(firstSync.errors().isEmpty());

		// 2. Second sync with unchanged CTag skips REPORT calls
		int reportsBefore = reportCount.get();
		var secondSync = syncService.syncAll(false);
		assertEquals(1, secondSync.calendarsSkippedUnchanged());
		assertEquals(reportsBefore, reportCount.get());

		// 3. UI endpoints render synced event & task
		mockMvc.perform(get("/calendar").with(user("simon")))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Dentist Appointment")));

		mockMvc.perform(get("/calendar/api/events")
						.with(user("simon"))
						.param("start", LocalDate.now().minusDays(2).toString())
						.param("end", LocalDate.now().plusDays(10).toString()))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Dentist Appointment")));

		// 4. Create a new task via POST /calendar/tasks -> pushed to Nextcloud mock via PUT
		CalDavCalendar personalCal = calendarRepo.findByHref("/remote.php/dav/calendars/simon/personal/").orElseThrow();
		assertEquals("#10b981", personalCal.getColor());

		mockMvc.perform(post("/calendar/tasks")
						.with(user("simon"))
						.with(csrf())
						.param("calendarId", Objects.requireNonNull(personalCal.getId()).toString())
						.param("summary", "File Tax Return")
						.param("priority", "1")
						.param("dueDate", LocalDate.now().plusDays(5).toString()))
				.andExpect(status().is3xxRedirection());

		assertEquals(2, storedTasks.size());

		// 5. Toggle existing task completed -> pushed via PUT with STATUS:COMPLETED
		CalDavTask slidesTask = taskRepo.findByCalendarIdAndHref(
				personalCal.getId(), "/remote.php/dav/calendars/simon/personal/task-1.ics").orElseThrow();
		assertFalse(slidesTask.isCompleted());

		mockMvc.perform(post("/calendar/tasks/" + slidesTask.getId() + "/toggle")
						.with(user("simon"))
						.with(csrf()))
				.andExpect(status().is3xxRedirection());

		CalDavTask reloaded = taskRepo.findById(Objects.requireNonNull(slidesTask.getId())).orElseThrow();
		assertTrue(reloaded.isCompleted());
		assertTrue(storedTasks.get("/remote.php/dav/calendars/simon/personal/task-1.ics").contains("STATUS:COMPLETED"));

		// 6. MCP tools expose Nextcloud calendars, events, and tasks
		assertEquals(1, mcpCalendarTools.listCalDavCalendars().size());
		assertTrue(mcpCalendarTools.getNextcloudEvents(7, "Personal", 10).stream()
				.anyMatch(m -> "Dentist Appointment".equals(m.get("summary"))));
		assertTrue(mcpCalendarTools.listNextcloudTasks(true, "Personal", null, 20).stream()
				.anyMatch(m -> "File Tax Return".equals(m.get("summary"))));
	}

	@Test
	void testAutoDiscoveryFromNextcloudSubpathDavRoot() throws Exception {
		mockServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		mockServer.createContext("/nextcloud/remote.php/dav", exchange -> {
			String method = exchange.getRequestMethod();
			String path = exchange.getRequestURI().getPath();
			String depth = exchange.getRequestHeaders().getFirst("Depth");

			if ("PROPFIND".equals(method) && "/nextcloud/remote.php/dav/".equals(path) && "0".equals(depth)) {
				String xml = """
						<?xml version="1.0" encoding="utf-8"?>
						<d:multistatus xmlns:d="DAV:">
						  <d:response>
						    <d:href>/nextcloud/remote.php/dav/</d:href>
						    <d:propstat><d:prop>
						      <d:current-user-principal>
						        <d:href>/nextcloud/remote.php/dav/principals/users/simon/</d:href>
						      </d:current-user-principal>
						    </d:prop></d:propstat>
						  </d:response>
						</d:multistatus>
						""";
				byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().add("Content-Type", "application/xml; charset=utf-8");
				exchange.sendResponseHeaders(207, bytes.length);
				exchange.getResponseBody().write(bytes);
				exchange.close();
				return;
			}

			if ("PROPFIND".equals(method) && "/nextcloud/remote.php/dav/principals/users/simon/".equals(path) && "0".equals(depth)) {
				String xml = """
						<?xml version="1.0" encoding="utf-8"?>
						<d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
						  <d:response>
						    <d:href>/nextcloud/remote.php/dav/principals/users/simon/</d:href>
						    <d:propstat><d:prop>
						      <c:calendar-home-set>
						        <d:href>/nextcloud/remote.php/dav/calendars/simon/</d:href>
						      </c:calendar-home-set>
						    </d:prop></d:propstat>
						  </d:response>
						</d:multistatus>
						""";
				byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().add("Content-Type", "application/xml; charset=utf-8");
				exchange.sendResponseHeaders(207, bytes.length);
				exchange.getResponseBody().write(bytes);
				exchange.close();
				return;
			}

			if ("PROPFIND".equals(method) && "/nextcloud/remote.php/dav/calendars/simon/".equals(path) && "1".equals(depth)) {
				String xml = """
						<?xml version="1.0" encoding="utf-8"?>
						<d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:cs="http://calendarserver.org/ns/">
						  <d:response>
						    <d:href>/nextcloud/remote.php/dav/calendars/simon/</d:href>
						    <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat>
						  </d:response>
						  <d:response>
						    <d:href>/nextcloud/remote.php/dav/calendars/simon/work/</d:href>
						    <d:propstat><d:prop>
						      <d:resourcetype><d:collection/><c:calendar/></d:resourcetype>
						      <d:displayname>Work</d:displayname>
						      <cs:getctag>ctag-work-1</cs:getctag>
						      <c:supported-calendar-component-set><c:comp name="VEVENT"/></c:supported-calendar-component-set>
						    </d:prop></d:propstat>
						  </d:response>
						</d:multistatus>
						""";
				byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().add("Content-Type", "application/xml; charset=utf-8");
				exchange.sendResponseHeaders(207, bytes.length);
				exchange.getResponseBody().write(bytes);
				exchange.close();
				return;
			}

			if ("REPORT".equals(method)) {
				String xml = "<?xml version=\"1.0\" encoding=\"utf-8\"?><d:multistatus xmlns:d=\"DAV:\"/>";
				byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().add("Content-Type", "application/xml; charset=utf-8");
				exchange.sendResponseHeaders(207, bytes.length);
				exchange.getResponseBody().write(bytes);
				exchange.close();
				return;
			}

			exchange.sendResponseHeaders(404, -1);
			exchange.close();
		});
		mockServer.start();

		int port = mockServer.getAddress().getPort();
		properties.setEnabled(true);
		properties.setBaseUrl("http://127.0.0.1:" + port + "/nextcloud/remote.php/dav");
		properties.setUsername("simon");
		properties.setPassword("app-password");

		var summary = syncService.syncAll(false);
		assertEquals(1, summary.calendarsDiscovered());
		assertEquals(1, summary.calendarsSynced());
		assertTrue(calendarRepo.findByHref("/nextcloud/remote.php/dav/calendars/simon/work/").isPresent());
	}

	@Test
	void testOneLevelSubtasksGroupingCreationAndDepthEnforcement() throws Exception {
		Map<String, String> storedTasks = new ConcurrentHashMap<>();
		storedTasks.put("/remote.php/dav/calendars/simon/tasks/anrufe.ics", """
				BEGIN:VCALENDAR
				VERSION:2.0
				PRODID:-//Nextcloud//EN
				BEGIN:VTODO
				UID:anrufe-uid
				DTSTAMP:20261225T100000Z
				SUMMARY:Anrufe
				STATUS:NEEDS-ACTION
				END:VTODO
				END:VCALENDAR
				""");
		storedTasks.put("/remote.php/dav/calendars/simon/tasks/abc-nord.ics", """
				BEGIN:VCALENDAR
				VERSION:2.0
				PRODID:-//Nextcloud//EN
				BEGIN:VTODO
				UID:abc-nord-uid
				DTSTAMP:20261225T100100Z
				SUMMARY:ABC Nord anrufen
				STATUS:NEEDS-ACTION
				RELATED-TO:anrufe-uid
				END:VTODO
				END:VCALENDAR
				""");

		mockServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		mockServer.createContext("/remote.php/dav/calendars/simon/", exchange -> {
			String method = exchange.getRequestMethod();
			String path = exchange.getRequestURI().getPath();
			String reqBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);

			if ("PROPFIND".equals(method)) {
				String xml = """
						<?xml version="1.0" encoding="utf-8"?>
						<d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:cs="http://calendarserver.org/ns/">
						  <d:response>
						    <d:href>/remote.php/dav/calendars/simon/</d:href>
						    <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat>
						  </d:response>
						  <d:response>
						    <d:href>/remote.php/dav/calendars/simon/tasks/</d:href>
						    <d:propstat><d:prop>
						      <d:resourcetype><d:collection/><c:calendar/></d:resourcetype>
						      <d:displayname>Tasks</d:displayname>
						      <cs:getctag>ctag-tasks-1</cs:getctag>
						      <c:supported-calendar-component-set><c:comp name="VTODO"/></c:supported-calendar-component-set>
						    </d:prop></d:propstat>
						  </d:response>
						</d:multistatus>
						""";
				byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().add("Content-Type", "application/xml; charset=utf-8");
				exchange.sendResponseHeaders(207, bytes.length);
				exchange.getResponseBody().write(bytes);
				exchange.close();
				return;
			}

			if ("REPORT".equals(method)) {
				StringBuilder sb = new StringBuilder();
				sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
						.append("<d:multistatus xmlns:d=\"DAV:\" xmlns:c=\"urn:ietf:params:xml:ns:caldav\">");
				for (var entry : storedTasks.entrySet()) {
					sb.append("<d:response>")
							.append("<d:href>").append(entry.getKey()).append("</d:href>")
							.append("<d:propstat><d:prop>")
							.append("<d:getetag>\"etag-").append(entry.getKey().hashCode()).append("\"</d:getetag>")
							.append("<c:calendar-data><![CDATA[").append(entry.getValue()).append("]]></c:calendar-data>")
							.append("</d:prop></d:propstat></d:response>");
				}
				sb.append("</d:multistatus>");
				byte[] bytes = sb.toString().getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().add("Content-Type", "application/xml; charset=utf-8");
				exchange.sendResponseHeaders(207, bytes.length);
				exchange.getResponseBody().write(bytes);
				exchange.close();
				return;
			}

			if ("PUT".equals(method)) {
				storedTasks.put(path, reqBody);
				exchange.getResponseHeaders().add("ETag", "\"etag-put-" + reqBody.hashCode() + "\"");
				exchange.sendResponseHeaders(201, -1);
				exchange.close();
				return;
			}
			exchange.sendResponseHeaders(405, -1);
			exchange.close();
		});
		mockServer.start();

		int port = mockServer.getAddress().getPort();
		properties.setEnabled(true);
		properties.setBaseUrl("http://127.0.0.1:" + port + "/remote.php/dav/calendars/simon/");
		properties.setUsername("simon");
		properties.setPassword("app-password");

		syncService.syncAll(false);

		CalDavCalendar tasksCal = calendarRepo.findByHref("/remote.php/dav/calendars/simon/tasks/").orElseThrow();
		CalDavTask anrufe = taskRepo.findByCalendarIdAndHref(
				Objects.requireNonNull(tasksCal.getId()), "/remote.php/dav/calendars/simon/tasks/anrufe.ics").orElseThrow();
		CalDavTask abcNord = taskRepo.findByCalendarIdAndHref(
				tasksCal.getId(), "/remote.php/dav/calendars/simon/tasks/abc-nord.ics").orElseThrow();

		// 1. Create second subtask "Waßer anrufen" under "Anrufe" via POST /calendar/tasks
		mockMvc.perform(post("/calendar/tasks")
						.with(user("simon"))
						.with(csrf())
						.param("calendarId", tasksCal.getId().toString())
						.param("parentTaskId", Objects.requireNonNull(anrufe.getId()).toString())
						.param("summary", "Waßer anrufen"))
				.andExpect(status().is3xxRedirection());

		assertEquals(3, storedTasks.size());
		assertTrue(storedTasks.values().stream()
				.anyMatch(v -> v.contains("Waßer anrufen") && v.contains("RELATED-TO:anrufe-uid")));

		// 2. Grouped view shows 1 top-level group "Anrufe" with 2 subtasks ("ABC Nord anrufen", "Waßer anrufen")
		var groups = syncService.listTaskGroups(tasksCal.getId(), "OPEN", null);
		assertEquals(1, groups.size());
		assertEquals("Anrufe", groups.getFirst().task().getSummary());
		assertEquals(2, groups.getFirst().totalSubtasks());
		assertEquals(0, groups.getFirst().completedSubtasks());
		assertEquals(2, groups.getFirst().subtasks().size());

		// 3. UI renders grouped parent + subtask progress pill + both subtasks
		mockMvc.perform(get("/calendar").with(user("simon")).param("tab", "TASKS"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Anrufe")))
				.andExpect(content().string(containsString("0/2 subtasks")))
				.andExpect(content().string(containsString("ABC Nord anrufen")))
				.andExpect(content().string(containsString("Waßer anrufen")));

		// 4. Attempting to add a level-2 subtask under "ABC Nord anrufen" is rejected
		assertThrows(IllegalArgumentException.class, () -> syncService.createTask(
				tasksCal.getId(), "Too Deep", null, null, 0, abcNord.getId()));

		// 5. Completing "ABC Nord anrufen" updates progress badge to 1/2 and preserves RELATED-TO on Nextcloud
		syncService.toggleTaskCompleted(Objects.requireNonNull(abcNord.getId()));
		assertTrue(storedTasks.get("/remote.php/dav/calendars/simon/tasks/abc-nord.ics").contains("RELATED-TO:anrufe-uid"));
		assertTrue(storedTasks.get("/remote.php/dav/calendars/simon/tasks/abc-nord.ics").contains("STATUS:COMPLETED"));

		var afterToggle = syncService.listTaskGroups(tasksCal.getId(), "OPEN", null);
		assertEquals(1, afterToggle.getFirst().completedSubtasks());
		assertEquals(1, afterToggle.getFirst().subtasks().size());
		assertEquals("Waßer anrufen", afterToggle.getFirst().subtasks().getFirst().getSummary());
	}
}
