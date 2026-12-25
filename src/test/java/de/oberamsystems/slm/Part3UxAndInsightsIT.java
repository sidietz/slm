package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.mcp.McpActivityTools;
import de.oberamsystems.slm.mcp.McpSessionTools;
import de.oberamsystems.slm.mcp.McpWellnessTools;
import de.oberamsystems.slm.model.Author;
import de.oberamsystems.slm.model.AuthorRepository;
import de.oberamsystems.slm.model.Book;
import de.oberamsystems.slm.model.BookRepository;
import de.oberamsystems.slm.model.CodingSession;
import de.oberamsystems.slm.model.CodingSessionRepository;
import de.oberamsystems.slm.model.Course;
import de.oberamsystems.slm.model.CourseRepository;
import de.oberamsystems.slm.model.Habit;
import de.oberamsystems.slm.model.HabitEntry;
import de.oberamsystems.slm.model.HabitEntryRepository;
import de.oberamsystems.slm.model.HabitRepository;
import de.oberamsystems.slm.model.Human;
import de.oberamsystems.slm.model.HumanRepository;
import de.oberamsystems.slm.model.Mood;
import de.oberamsystems.slm.model.MoodRepository;
import de.oberamsystems.slm.model.Press;
import de.oberamsystems.slm.model.PressRepository;
import de.oberamsystems.slm.model.Session;
import de.oberamsystems.slm.model.SessionRepository;
import de.oberamsystems.slm.model.SleepSession;
import de.oberamsystems.slm.model.SleepSessionRepository;
import de.oberamsystems.slm.model.SportSession;
import de.oberamsystems.slm.model.SportSessionRepository;
import de.oberamsystems.slm.service.LearningPlanService;

@Transactional
public class Part3UxAndInsightsIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private SessionRepository sessionRepo;

	@Autowired
	private CodingSessionRepository codingRepo;

	@Autowired
	private SleepSessionRepository sleepRepo;

	@Autowired
	private SportSessionRepository sportRepo;

	@Autowired
	private MoodRepository moodRepo;

	@Autowired
	private HabitRepository habitRepo;

	@Autowired
	private HabitEntryRepository habitEntryRepo;

	@Autowired
	private HumanRepository humanRepo;

	@Autowired
	private CourseRepository courseRepo;

	@Autowired
	private AuthorRepository authorRepo;

	@Autowired
	private PressRepository pressRepo;

	@Autowired
	private BookRepository bookRepo;

	@Autowired
	private LearningPlanService learningPlanService;

	@Autowired
	private McpSessionTools mcpSessionTools;

	@Autowired
	private McpActivityTools mcpActivityTools;

	@Autowired
	private McpWellnessTools mcpWellnessTools;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = webAppContextSetup(context).apply(springSecurity()).build();
	}

	@Test
	void e1LiveSessionTimerStartPauseResumeStopAndMcpToolsWork() throws Exception {
		// 1. Start via REST API
		mockMvc.perform(post("/sessions/api/timer/start")
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"sessionType\":\"CODING\",\"project\":\"SLM Part 3\",\"comment\":\"Building timer\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.active").value(true))
				.andExpect(jsonPath("$.sessionType").value("CODING"))
				.andExpect(jsonPath("$.paused").value(false));

		// 2. Active check via GET & MCP
		Map<String, Object> active = mcpSessionTools.getActiveSessionTimer();
		assertEquals(Boolean.TRUE, active.get("active"));
		String sessionId = String.valueOf(active.get("sessionId"));
		assertNotNull(sessionId);

		// 3. Second concurrent start is rejected
		mockMvc.perform(post("/sessions/api/timer/start")
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"sessionType\":\"MEDITATION\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value("ERROR"));

		// 4. Pause -> verify paused_at persisted -> Resume -> Stop via MCP
		Map<String, Object> paused = mcpSessionTools.pauseSessionTimer(sessionId);
		assertEquals(Boolean.TRUE, paused.get("paused"));
		assertNotNull(paused.get("pausedAt"));

		Session persisted = sessionRepo.findById(UUID.fromString(sessionId)).orElseThrow();
		assertTrue(persisted.isPaused());

		Map<String, Object> resumed = mcpSessionTools.resumeSessionTimer(sessionId);
		assertEquals(Boolean.FALSE, resumed.get("paused"));

		Map<String, Object> stopped = mcpSessionTools.stopSessionTimer(sessionId, 5, "Finished timer cleanly");
		assertEquals("COMPLETED", stopped.get("status"));
		assertEquals(5, stopped.get("focusRating"));

		// 5. After stop, timer is inactive again
		mockMvc.perform(get("/sessions/api/timer/active"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.active").value(false));
	}

	@Test
	void e2UniversalSearchFindsAcrossMultipleSlmDomainsAndMcpTool() throws Exception {
		Human h = new Human();
		h.setFirstname("Zaphod");
		h.setLastname("QuantumBeeblebrox");
		humanRepo.saveAndFlush(h);

		Course c = new Course("Quantum Computing Seminar", "QC-900", "WS 2026/27", new BigDecimal("5.0"), null);
		c = courseRepo.saveAndFlush(c);

		Author author = new Author();
		author.setFirstname("Richard");
		author.setLastname("Feynman");
		author = authorRepo.saveAndFlush(author);

		Press press = new Press();
		press.setName("Addison-Wesley");
		press.setHq("Boston");
		press = pressRepo.saveAndFlush(press);

		Book b = new Book();
		b.setTitle("Quantum Mechanics Demystified");
		b.setIsbn("9780000000001");
		b.setAuthor(author);
		b.setPress(press);
		bookRepo.saveAndFlush(b);

		learningPlanService.createPlan("Quantum Exam Plan", c.getId(), LocalDate.now(TimeZoneConfig.getZoneId()).plusDays(10), null, null);

		mockMvc.perform(get("/search/api").param("q", "Quantum"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalCount", greaterThanOrEqualTo(4)))
				.andExpect(jsonPath("$.groups[*].category", hasItem("People & Contacts")))
				.andExpect(jsonPath("$.groups[*].category", hasItem("University Courses")))
				.andExpect(jsonPath("$.groups[*].category", hasItem("Learning Plans")))
				.andExpect(jsonPath("$.groups[*].category", hasItem("Books")));

		Map<String, Object> mcpRes = mcpActivityTools.universalSearch("Quantum", 5);
		assertTrue(((Integer) mcpRes.get("totalCount")) >= 4);
	}

	@Test
	void e3LifeInsightsDashboardApiAndMcpToolPreserveFourPillarsPurity() throws Exception {
		ZoneId zone = TimeZoneConfig.getZoneId();
		LocalDate today = LocalDate.now(zone);
		OffsetDateTime now = today.atTime(10, 0).atZone(zone).toOffsetDateTime();

		CodingSession cs = new CodingSession();
		cs.setProject("Insights Test");
		cs.setStart(now);
		cs.setEnd(now.plusHours(2));
		cs.setStatus("COMPLETED");
		codingRepo.saveAndFlush(cs);

		SleepSession slp = new SleepSession();
		slp.setStart(now.minusHours(8));
		slp.setEnd(now);
		slp.setDeepSleepDuration(Duration.ofHours(2));
		slp.setRemSleepDuration(Duration.ofHours(2));
		slp.setLightSleepDuration(Duration.ofHours(4));
		slp.setFocusRating(4);
		slp.setStatus("COMPLETED");
		sleepRepo.saveAndFlush(slp);

		SportSession sp = new SportSession();
		sp.setStart(now.plusHours(3));
		sp.setEnd(now.plusHours(4));
		sp.setStatus("COMPLETED");
		sportRepo.saveAndFlush(sp);

		moodRepo.saveAndFlush(new Mood(null, today, 8, 7, 3));

		Habit habit = habitRepo.saveAndFlush(new Habit(null, "Daily Stretching"));
		habitEntryRepo.saveAndFlush(new HabitEntry(null, habit, now));

		// 1. HTML Dashboard renders cleanly
		mockMvc.perform(get("/insights").param("range", "30D"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Life Insights &amp; Analytics")))
				.andExpect(content().string(containsString("Four Pillars Balance")))
				.andExpect(content().string(containsString("Daily Stretching")));

		// 2. JSON API preserves ADR 012 Net Focused Time purity (2.0h coding, NOT 10.0h with sleep!)
		mockMvc.perform(get("/insights/api/summary").param("range", "30D"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.productivityHours").value(2.0))
				.andExpect(jsonPath("$.sportHours").value(1.0))
				.andExpect(jsonPath("$.avgSleepHours").value(8.0))
				.andExpect(jsonPath("$.avgHappiness").value(8.0))
				.andExpect(jsonPath("$.longestActiveHabitStreak").value(1));

		// 3. MCP getLifeInsights tool returns consistent summary
		Map<String, Object> mcpInsights = mcpWellnessTools.getLifeInsights("30D");
		assertEquals(2.0, mcpInsights.get("productivityHours"));
		assertEquals(1.0, mcpInsights.get("sportHours"));
		assertEquals(8.0, mcpInsights.get("avgSleepHours"));
		assertFalse(((java.util.List<?>) mcpInsights.get("correlations")).isEmpty());
	}
}
