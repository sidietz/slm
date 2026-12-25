package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.mcp.McpSessionTools;
import de.oberamsystems.slm.model.Employer;
import de.oberamsystems.slm.model.EmployerRepository;
import de.oberamsystems.slm.model.FreelanceSession;
import de.oberamsystems.slm.model.FreelanceSessionRepository;

@Transactional
public class ChatIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private McpSessionTools mcpSessionTools;

	@Autowired
	private EmployerRepository employerRepo;

	@Autowired
	private FreelanceSessionRepository freelanceRepo;

	@MockitoBean
	private ChatModel chatModel;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = webAppContextSetup(context).apply(springSecurity()).build();
		when(chatModel.getOptions()).thenReturn(ChatOptions.builder().model("Qwen4-35B-A3B").build());
		when(chatModel.call(any(Prompt.class)))
				.thenReturn(new ChatResponse(List.of(new Generation(
						new AssistantMessage("Recorded working session from 08:15 to 16:45.")))));
	}

	@Test
	void chatPageRendersWithConfiguredModelAndContextWindow() throws Exception {
		mockMvc.perform(get("/chat"))
				.andExpect(status().isOk())
				.andExpect(view().name("chat"))
				.andExpect(content().string(containsString("Qwen4-35B-A3B")))
				.andExpect(content().string(containsString("http://192.168.168.55:9931")))
				.andExpect(content().string(containsString("100,000")))
				.andExpect(content().string(containsString("tool-domain-select")))
				.andExpect(content().string(containsString("Calendar &amp; Tasks")));
	}

	@Test
	void chatMessageAndResetEndpointsWork() throws Exception {
		mockMvc.perform(post("/chat/message")
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"message\": \"Record a working session from 8.15 am to 4.45 pm\", \"toolDomain\": \"CALENDAR_TASKS\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.reply").value("Recorded working session from 08:15 to 16:45."))
				.andExpect(jsonPath("$.model").value("Qwen4-35B-A3B"))
				.andExpect(jsonPath("$.contextWindowTokens").value(100000))
				.andExpect(jsonPath("$.toolDomain").value("CALENDAR_TASKS"))
				.andExpect(jsonPath("$.activeToolCount").isNumber())
				.andExpect(jsonPath("$.error").value(false));

		mockMvc.perform(post("/chat/reset").with(csrf()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CLEARED"));
	}

	@Test
	void indexShowsChatButtonToTheLeftOfSessionsHub() throws Exception {
		MvcResult result = mockMvc.perform(get("/"))
				.andExpect(status().isOk())
				.andReturn();

		String html = result.getResponse().getContentAsString();
		int chatIdx = html.indexOf("href=\"/chat\"");
		int sessionsIdx = html.indexOf("href=\"/sessions\"");
		assertTrue(chatIdx > 0, "Expected /chat link on index page");
		assertTrue(sessionsIdx > 0, "Expected /sessions link on index page");
		assertTrue(chatIdx < sessionsIdx, "Expected /chat button to appear to the left of /sessions");
	}

	@Test
	void subpageHeaderShowsChatButtonBetweenBackAndHome() throws Exception {
		MvcResult result = mockMvc.perform(get("/activity-management"))
				.andExpect(status().isOk())
				.andReturn();

		String html = result.getResponse().getContentAsString();
		int headerStart = html.indexOf("<header");
		int headerEnd = html.indexOf("</header>");
		String headerHtml = html.substring(headerStart, headerEnd);

		int backIdx = headerHtml.indexOf("bi-arrow-left");
		int chatIdx = headerHtml.indexOf("href=\"/chat\"");
		int homeIdx = headerHtml.indexOf("bi-house-door-fill");

		assertTrue(backIdx > 0, "Expected back button in header");
		assertTrue(chatIdx > 0, "Expected chat button in header");
		assertTrue(homeIdx > 0, "Expected home button in header");
		assertTrue(backIdx < chatIdx && chatIdx < homeIdx,
				"Expected chat button between Back and Home buttons in header");
	}

	@Test
	void mcpLogFreelanceSessionInheritsClientAndHourlyRateFromLastSession() {
		Employer acme = employerRepo.save(new Employer("Acme Consulting GmbH"));

		FreelanceSession previous = new FreelanceSession();
		previous.setEmployer(acme);
		previous.setProject("Platform Modernization");
		previous.setHourlyRate(new BigDecimal("115.00"));
		previous.setBillable(Boolean.TRUE);
		previous.setTaskCategory("Architecture");
		previous.setStart(OffsetDateTime.of(2026, 12, 10, 9, 0, 0, 0,
				TimeZoneConfig.getZoneId().getRules().getOffset(java.time.Instant.now())));
		previous.setEnd(previous.getStart().plusHours(8));
		previous.setBreakDuration(Duration.ofMinutes(30));
		previous.setStatus("COMPLETED");
		freelanceRepo.save(previous);

		List<Map<String, Object>> recent = mcpSessionTools.getRecentFreelanceSessions(1);
		assertEquals(1, recent.size());
		assertEquals("Acme Consulting GmbH", recent.get(0).get("employerName"));
		assertEquals(0, new BigDecimal("115.00").compareTo((BigDecimal) recent.get(0).get("hourlyRate")));

		Map<String, Object> created = mcpSessionTools.logFreelanceSession(
				"2026-12-11T08:15",
				"2026-12-11T16:45",
				null, null, null, null, null, null,
				null, null, null, null, null);

		assertEquals("SUCCESS", created.get("status"));
		assertNotNull(created.get("id"));
		assertEquals("Acme Consulting GmbH", created.get("employerName"));
		assertEquals("Platform Modernization", created.get("project"));
		assertEquals(0, new BigDecimal("115.00").compareTo((BigDecimal) created.get("hourlyRate")));
		assertEquals(Boolean.TRUE, created.get("billable"));
		assertEquals("Architecture", created.get("taskCategory"));
		assertEquals(510L, created.get("durationMinutes"));

		@SuppressWarnings("unchecked")
		List<String> inherited = (List<String>) created.get("inheritedFields");
		assertTrue(inherited.contains("employer"));
		assertTrue(inherited.contains("hourlyRate"));
		assertTrue(inherited.contains("project"));
	}
}
