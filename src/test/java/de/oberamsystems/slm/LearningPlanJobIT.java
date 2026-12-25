package de.oberamsystems.slm;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.mcp.McpAcademicTools;
import de.oberamsystems.slm.model.Course;
import de.oberamsystems.slm.model.CourseRepository;
import de.oberamsystems.slm.model.LearningPlanGenerationJobRepository;
import de.oberamsystems.slm.model.LearningPlanRepository;
import de.oberamsystems.slm.model.LectureNote;
import de.oberamsystems.slm.model.LectureNoteRepository;
import de.oberamsystems.slm.service.LearningPlanService;

/**
 * Non-@Transactional integration test verifying real cross-thread background job execution
 * against the shared Testcontainers PostgreSQL database.
 */
public class LearningPlanJobIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private CourseRepository courseRepo;

	@Autowired
	private LectureNoteRepository lectureNoteRepo;

	@Autowired
	private LearningPlanGenerationJobRepository jobRepo;

	@Autowired
	private LearningPlanRepository planRepo;

	@Autowired
	private LearningPlanService learningPlanService;

	@Autowired
	private McpAcademicTools mcpAcademicTools;

	private MockMvc mockMvc;
	private Long createdCourseId;

	@BeforeEach
	void setUp() {
		mockMvc = webAppContextSetup(context).apply(springSecurity()).build();
	}

	@AfterEach
	void tearDown() {
		if (createdCourseId != null) {
			for (var p : learningPlanService.listPlansForCourse(createdCourseId)) {
				if (p.getId() != null) {
					learningPlanService.deletePlan(p.getId());
				}
			}
			jobRepo.deleteAll(jobRepo.findTop10ByCourseIdOrderByCreatedAtDesc(createdCourseId));
			courseRepo.deleteById(createdCourseId);
			createdCourseId = null;
		}
	}

	@Test
	void asyncJobQueueDispatchesImmediatelyCompletesInBackgroundAndWorksViaApiAndMcp() throws Exception {
		Course course = new Course("Clean Code Async IT", "CC-99", "WS 2026/27", new BigDecimal("5.0"), null);
		course = courseRepo.saveAndFlush(course);
		createdCourseId = Objects.requireNonNull(course.getId());

		LectureNote note = new LectureNote(course, "SOLID Principles", 1, LocalDate.of(2026, 12, 1),
				"## Single Responsibility\nOne reason to change.\n## Open-Closed Principle\nOpen for extension.");
		note.setExamRelevanceRating(5);
		lectureNoteRepo.saveAndFlush(note);

		// 1. Dispatch via Web POST -> returns 302 immediately without blocking
		mockMvc.perform(post("/learning-plans/generate")
						.with(csrf())
						.param("courseId", String.valueOf(createdCourseId))
						.param("useAi", "false")
						.param("returnTo", "course"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/courses/" + createdCourseId));

		// 2. Poll until background worker completes the job
		long deadline = System.currentTimeMillis() + 10_000;
		String completedPlanId = null;
		while (System.currentTimeMillis() < deadline) {
			Map<String, Object> snap = mcpAcademicTools.listLearningPlanJobs(createdCourseId);
			@SuppressWarnings("unchecked")
			var jobs = (java.util.List<Map<String, Object>>) snap.get("jobs");
			if (jobs != null && !jobs.isEmpty() && "COMPLETED".equals(jobs.getFirst().get("status"))) {
				completedPlanId = String.valueOf(jobs.getFirst().get("resultPlanId"));
				break;
			}
			Thread.sleep(50);
		}
		assertNotNull(completedPlanId, "Background job should complete and link a resultPlanId");
		assertTrue(planRepo.existsById(UUID.fromString(completedPlanId)));

		// 3. Verify live polling JSON endpoint exposes the completed job & maxConcurrency=1
		mockMvc.perform(get("/learning-plans/api/jobs").param("courseId", String.valueOf(createdCourseId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.maxConcurrency").value(1))
				.andExpect(jsonPath("$.jobs[*].status", hasItem("COMPLETED")))
				.andExpect(jsonPath("$.jobs[*].resultPlanId", hasItem(completedPlanId)));

		// 4. Verify MCP enqueueLearningPlanGeneration + getLearningPlanJob end-to-end
		Map<String, Object> enqueued = mcpAcademicTools.enqueueLearningPlanGeneration(
				createdCourseId, 1, null, "MCP Async Plan", null, null, false);
		assertEquals("QUEUED", enqueued.get("statusResult"));
		assertEquals(1, enqueued.get("maxConcurrency"));
		String mcpJobId = String.valueOf(enqueued.get("jobId"));

		long deadline2 = System.currentTimeMillis() + 10_000;
		Map<String, Object> jobView = mcpAcademicTools.getLearningPlanJob(mcpJobId);
		while (System.currentTimeMillis() < deadline2 && !"COMPLETED".equals(jobView.get("status"))) {
			Thread.sleep(50);
			jobView = mcpAcademicTools.getLearningPlanJob(mcpJobId);
		}
		assertEquals("COMPLETED", jobView.get("status"));
		assertNotNull(jobView.get("resultPlanId"));
	}
}
