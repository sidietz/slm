package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.mcp.McpDateTools;
import de.oberamsystems.slm.model.DateCategory;
import de.oberamsystems.slm.model.DateStatus;
import de.oberamsystems.slm.model.Human;
import de.oberamsystems.slm.model.HumanCategory;
import de.oberamsystems.slm.model.HumanRepository;
import de.oberamsystems.slm.model.Point;
import de.oberamsystems.slm.model.PointRepository;
import de.oberamsystems.slm.model.RomanticDate;
import de.oberamsystems.slm.model.RomanticDateRepository;
import jakarta.persistence.EntityManager;

@Transactional
public class RomanticDateIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private RomanticDateRepository dateRepo;

	@Autowired
	private HumanRepository humanRepo;

	@Autowired
	private PointRepository pointRepo;

	@Autowired
	private McpDateTools mcpDateTools;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		this.mockMvc = webAppContextSetup(context)
				.apply(springSecurity())
				.build();
	}

	@Test
	void testRomanticDateCrudFilteringDurationAndLevels() throws Exception {
		Human partner = humanRepo.saveAndFlush(new Human(null, "Elena", "Muster", LocalDate.of(1995, 7, 14), HumanCategory.PARTNER));
		Point point = pointRepo.saveAndFlush(new Point(null, "Osteria Italiana", "Schwabing", 48.155, 11.582, false));

		// 1. Create a completed dinner date (Level 3, Rating 5, 2h 30m)
		mockMvc.perform(post("/dates")
						.with(csrf())
						.param("humanId", partner.getId().toString())
						.param("title", "Candlelight Dinner at Osteria")
						.param("dateNumber", "3")
						.param("category", "DINNER")
						.param("status", "COMPLETED")
						.param("start", "2026-12-05T19:00")
						.param("end", "2026-12-05T21:30")
						.param("location", "Osteria Italiana")
						.param("pointId", point.getId().toString())
						.param("cost", "84.50")
						.param("significance", "3")
						.param("rating", "5")
						.param("highlights", "Tiramisu and long walk afterwards")
						.param("notes", "Book terrace next summer"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/dates"));

		// 2. Create a planned zoo date idea (Level 2)
		mockMvc.perform(post("/dates")
						.with(csrf())
						.param("humanId", partner.getId().toString())
						.param("title", "Tierpark Hellabrunn")
						.param("category", "ZOO")
						.param("status", "PLANNED")
						.param("start", "2026-12-12T10:00")
						.param("significance", "2"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/dates"));

		entityManager.flush();
		entityManager.clear();

		assertEquals(2, dateRepo.count());
		RomanticDate dinner = dateRepo.findAllByOrderByStartDesc().stream()
				.filter(d -> d.getCategory() == DateCategory.DINNER)
				.findFirst().orElseThrow();
		assertNotNull(dinner.getId());
		assertEquals(Duration.ofMinutes(150), dinner.getDuration());
		assertEquals(3, dinner.getSignificance());
		assertEquals(5, dinner.getRating());
		assertEquals(new BigDecimal("84.50"), dinner.getCost());

		// 3. Verify GET /dates renders KPIs, level & rating, and formatted datetime-local data-* attributes
		mockMvc.perform(get("/dates"))
				.andExpect(status().isOk())
				.andExpect(view().name("dates"))
				.andExpect(model().attribute("totalDatesCount", 2))
				.andExpect(model().attribute("plannedCount", 1L))
				.andExpect(model().attribute("avgRating", "5.0"))
				.andExpect(model().attribute("totalDuration", "2h 30m"))
				.andExpect(model().attribute("totalCost", new BigDecimal("84.50")))
				.andExpect(content().string(containsString("Candlelight Dinner at Osteria")))
				.andExpect(content().string(containsString("Tierpark Hellabrunn")))
				.andExpect(content().string(containsString("Significance 3/5")))
				.andExpect(content().string(containsString("data-start=\"2026-12-05T19:00\"")))
				.andExpect(content().string(containsString("data-end=\"2026-12-05T21:30\"")))
				.andExpect(content().string(containsString("data-significance=\"3\"")));

		// 4. Filter by category=ZOO excludes dinner
		mockMvc.perform(get("/dates").param("category", "ZOO"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Tierpark Hellabrunn")))
				.andExpect(content().string(not(containsString("Candlelight Dinner at Osteria"))));

		// 5. Quick status advance on zoo date (PLANNED -> COMPLETED)
		RomanticDate zoo = dateRepo.findAllByOrderByStartDesc().stream()
				.filter(d -> d.getCategory() == DateCategory.ZOO)
				.findFirst().orElseThrow();

		mockMvc.perform(post("/dates/" + zoo.getId() + "/status")
						.with(csrf())
						.param("status", "COMPLETED"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/dates"));

		entityManager.flush();
		entityManager.clear();
		assertEquals(DateStatus.COMPLETED, dateRepo.findById(zoo.getId()).orElseThrow().getStatus());

		// 6. Edit existing dinner date in place (must not duplicate)
		mockMvc.perform(post("/dates")
						.with(csrf())
						.param("id", dinner.getId().toString())
						.param("humanId", partner.getId().toString())
						.param("title", "Anniversary Dinner at Osteria")
						.param("category", "DINNER")
						.param("status", "COMPLETED")
						.param("start", "2026-12-05T19:00")
						.param("end", "2026-12-05T22:00")
						.param("significance", "5")
						.param("rating", "5")
						.param("cost", "95.00"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/dates"));

		assertEquals(2, dateRepo.count());
		entityManager.clear();
		RomanticDate updated = dateRepo.findById(dinner.getId()).orElseThrow();
		assertEquals("Anniversary Dinner at Osteria", updated.getTitle());
		assertEquals(5, updated.getSignificance());
		assertEquals(Duration.ofHours(3), updated.getDuration());

		// 7. Delete date
		mockMvc.perform(post("/dates/" + dinner.getId() + "/delete").with(csrf()))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/dates"));

		assertFalse(dateRepo.existsById(dinner.getId()));
		assertEquals(1, dateRepo.count());
	}

	@Test
	void testNavigationLinksAndMcpDateTools() throws Exception {
		Human partner = humanRepo.saveAndFlush(new Human(null, "Sophie", "Bauer", LocalDate.of(1994, 2, 20), HumanCategory.PARTNER));

		mockMvc.perform(get("/human-management"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("/dates")));

		mockMvc.perform(get("/humans"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("/dates?humanId=" + partner.getId())));

		Map<String, Object> created = mcpDateTools.createDate(
				partner.getId(), "Therme Erding Sauna", "2026-12-20T14:00", "2026-12-20T20:00",
				"SAUNA", "PLANNED", 4, "Erding", new BigDecimal("78.00"), null, null, "Bring towels");
		assertEquals("Therme Erding Sauna", created.get("title"));
		assertEquals("SAUNA", created.get("category"));
		assertEquals(4, created.get("significance"));

		List<Map<String, Object>> queried = mcpDateTools.getDates("Sophie", "PLANNED", "SAUNA", 2026);
		assertEquals(1, queried.size());

		Map<String, Object> completed = mcpDateTools.updateDateStatus((String) created.get("id"), "COMPLETED", 5, "Super relaxing");
		assertEquals("COMPLETED", completed.get("status"));
		assertEquals(5, completed.get("rating"));
	}
}
