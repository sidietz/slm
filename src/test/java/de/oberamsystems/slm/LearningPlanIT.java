package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.mcp.McpAcademicTools;
import de.oberamsystems.slm.model.Course;
import de.oberamsystems.slm.model.CourseRepository;
import de.oberamsystems.slm.model.LearningPlan;
import de.oberamsystems.slm.model.LearningPlanRepository;
import de.oberamsystems.slm.model.LearningPlanTopic;
import de.oberamsystems.slm.model.LearningTopicStatus;
import de.oberamsystems.slm.model.LectureNote;
import de.oberamsystems.slm.model.LectureNoteRepository;
import de.oberamsystems.slm.model.StatusEnum;
import de.oberamsystems.slm.service.LearningPlanService;

@Transactional
public class LearningPlanIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private CourseRepository courseRepo;

	@Autowired
	private LectureNoteRepository lectureNoteRepo;

	@Autowired
	private LearningPlanRepository learningPlanRepo;

	@Autowired
	private LearningPlanService learningPlanService;

	@Autowired
	private McpAcademicTools mcpAcademicTools;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = webAppContextSetup(context).apply(springSecurity()).build();
	}

	@Test
	void learningPlanManualLifecycleUiAndCourseDetailIntegration() throws Exception {
		ZoneId zone = TimeZoneConfig.getZoneId();
		Course course = new Course("Datenbanksysteme", "IN0008", "WS 2026/27", new BigDecimal("6.0"), null);
		course.setExamDate(OffsetDateTime.now(zone).plusDays(20));
		course = courseRepo.saveAndFlush(course);
		Long courseId = Objects.requireNonNull(course.getId());

		// 1. Create plan via HTTP POST
		mockMvc.perform(post("/learning-plans")
						.with(csrf())
						.param("title", "Klausurvorbereitung DBS")
						.param("courseId", String.valueOf(courseId))
						.param("description", "Focus on SQL & Transactions"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrlPattern("/learning-plans/*"));

		List<LearningPlan> coursePlans = learningPlanService.listPlansForCourse(courseId);
		assertEquals(1, coursePlans.size());
		LearningPlan plan = coursePlans.getFirst();
		UUID planId = Objects.requireNonNull(plan.getId());
		// Target date defaulted to course exam date
		assertEquals(course.getExamDate().atZoneSameInstant(zone).toLocalDate(), plan.getTargetDate());

		// 2. Add two topics, reorder, cycle status to MASTERED -> auto-completes plan
		LearningPlanTopic t1 = learningPlanService.addTopic(planId, "Relational Algebra", "- Selection\n- Projection\n- Join", 5, 60, null, null);
		LearningPlanTopic t2 = learningPlanService.addTopic(planId, "ACID & Isolation Levels", "- 2PL\n- Snapshot Isolation", 4, 45, null, null);

		mockMvc.perform(post("/learning-plans/" + planId + "/topics/" + t2.getId() + "/move")
						.with(csrf())
						.param("direction", "up"))
				.andExpect(status().is3xxRedirection());

		List<LearningPlanTopic> reordered = learningPlanService.getTopics(planId);
		assertEquals(t2.getId(), reordered.get(0).getId());
		assertEquals(t1.getId(), reordered.get(1).getId());

		mockMvc.perform(post("/learning-plans/" + planId + "/topics/" + t1.getId() + "/status")
						.with(csrf())
						.param("status", "MASTERED"))
				.andExpect(status().is3xxRedirection());
		mockMvc.perform(post("/learning-plans/" + planId + "/topics/" + t2.getId() + "/status")
						.with(csrf())
						.param("status", "MASTERED"))
				.andExpect(status().is3xxRedirection());

		LearningPlan updatedPlan = learningPlanService.getPlanOrThrow(planId);
		assertEquals(StatusEnum.COMPLETED, updatedPlan.getStatus());

		// 3. Render /learning-plans, /learning-plans/{id}, and /courses/{id}
		mockMvc.perform(get("/learning-plans"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Klausurvorbereitung DBS")));

		mockMvc.perform(get("/learning-plans/" + planId))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Relational Algebra")))
				.andExpect(content().string(containsString("ACID &amp; Isolation Levels")));

		mockMvc.perform(get("/courses/" + courseId))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Learning Plans")))
				.andExpect(content().string(containsString("Klausurvorbereitung DBS")));
	}

	@Test
	void generateLearningPlanFromLectureNotesViaUiAndMcpTools() throws Exception {
		ZoneId zone = TimeZoneConfig.getZoneId();
		Course course = new Course("IT-Sicherheit", "IN2101", "WS 2026/27", new BigDecimal("5.0"), null);
		course.setExamDate(OffsetDateTime.now(zone).plusDays(14));
		course = courseRepo.saveAndFlush(course);
		Long courseId = Objects.requireNonNull(course.getId());

		LectureNote n1 = new LectureNote(course, "Symmetrische Kryptographie", 1, LocalDate.of(2026, 10, 20),
				"## AES Blockchiffre\nSubBytes, ShiftRows, MixColumns, AddRoundKey.\n## Betriebsmodi\nCBC, CTR, GCM (AEAD).");
		n1.setKeyConcepts("AES, CBC, GCM, AEAD");
		n1.setExamRelevanceRating(5);
		n1 = lectureNoteRepo.saveAndFlush(n1);

		LectureNote n2 = new LectureNote(course, "Asymmetrische Verfahren", 2, LocalDate.of(2026, 10, 27),
				"## RSA Grundlagen\nEuler-Phi, modulare Exponentiation, OAEP Padding.");
		n2.setKeyConcepts("RSA, OAEP");
		n2.setExamRelevanceRating(4);
		n2.setHasHomework(true);
		n2.setHomeworkTodo("Aufgabenblatt 2: RSA Schlüsselerzeugung berechnen");
		n2 = lectureNoteRepo.saveAndFlush(n2);

		// 1. Inspect full lecture note via MCP getLectureNote
		Map<String, Object> fetchedNote = mcpAcademicTools.getLectureNote(Objects.requireNonNull(n1.getId()).toString());
		assertEquals("Symmetrische Kryptographie", fetchedNote.get("title"));
		assertTrue(String.valueOf(fetchedNote.get("contentMarkdown")).contains("AES Blockchiffre"));

		// 2. Auto-generate full-course learning plan via MCP tool (deterministic useAi=false for fast offline test)
		Map<String, Object> genFull = mcpAcademicTools.generateLearningPlanFromLectureNotes(
				courseId, null, null, null, null, null, false);
		assertEquals("SUCCESS", genFull.get("statusResult"));
		assertEquals(2, genFull.get("sourceNotesCount"));
		assertEquals(4, genFull.get("generatedTopicCount")); // 2 headings from n1 + 1 heading from n2 + 1 homework from n2
		String fullPlanId = String.valueOf(genFull.get("id"));
		assertNotNull(fullPlanId);

		// 3. Auto-generate single-lecture learning plan (only lecture #2) via MCP tool
		Map<String, Object> genSingle = mcpAcademicTools.generateLearningPlanFromLectureNotes(
				courseId, 2, null, "Lernplan VL 2 RSA", null, null, false);
		assertEquals("SUCCESS", genSingle.get("statusResult"));
		assertEquals(1, genSingle.get("sourceNotesCount"));
		assertEquals(2, genSingle.get("generatedTopicCount"));
		String singlePlanId = String.valueOf(genSingle.get("id"));

		// 4. Verify listLearningPlans, getLearningPlan, addLearningPlanTopic, updateLearningPlanTopicStatus, deleteLearningPlan
		List<Map<String, Object>> listed = mcpAcademicTools.listLearningPlans(courseId, null);
		assertEquals(2, listed.size());

		Map<String, Object> detail = mcpAcademicTools.getLearningPlan(singlePlanId);
		assertEquals("Lernplan VL 2 RSA", detail.get("title"));

		Map<String, Object> addedTopic = mcpAcademicTools.addLearningPlanTopic(
				singlePlanId, "Diffie-Hellman Schlüsseltausch", "- Diskreter Logarithmus", 4, 30, null, null);
		String addedTopicId = String.valueOf(addedTopic.get("id"));

		Map<String, Object> updatedTopic = mcpAcademicTools.updateLearningPlanTopicStatus(
				singlePlanId, addedTopicId, "MASTERED", null, null, 5);
		assertEquals(LearningTopicStatus.MASTERED.name(), updatedTopic.get("status"));
		assertEquals((short) 5, updatedTopic.get("priority"));

		Map<String, Object> deleted = mcpAcademicTools.deleteLearningPlan(singlePlanId);
		assertEquals("DELETED", deleted.get("status"));
		assertFalse(learningPlanRepo.existsById(UUID.fromString(singlePlanId)));

		// 5. Verify UI POST /learning-plans/generate endpoint works end-to-end
		mockMvc.perform(post("/learning-plans/generate")
						.with(csrf())
						.param("courseId", String.valueOf(courseId))
						.param("lectureNumber", "1")
						.param("useAi", "false"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrlPattern("/learning-plans/*"));

		assertTrue(learningPlanRepo.existsById(UUID.fromString(fullPlanId)));
	}
}
