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
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.mcp.McpGiftTools;
import de.oberamsystems.slm.model.Gift;
import de.oberamsystems.slm.model.GiftDirection;
import de.oberamsystems.slm.model.GiftOccasion;
import de.oberamsystems.slm.model.GiftRepository;
import de.oberamsystems.slm.model.GiftStatus;
import de.oberamsystems.slm.model.Human;
import de.oberamsystems.slm.model.HumanCategory;
import de.oberamsystems.slm.model.HumanRepository;
import de.oberamsystems.slm.model.Vendor;
import de.oberamsystems.slm.model.VendorRepository;
import jakarta.persistence.EntityManager;

@Transactional
public class GiftIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private GiftRepository giftRepo;

	@Autowired
	private HumanRepository humanRepo;

	@Autowired
	private VendorRepository vendorRepo;

	@Autowired
	private McpGiftTools mcpGiftTools;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		this.mockMvc = webAppContextSetup(context)
				.apply(springSecurity())
				.build();
	}

	@Test
	void testGiftCrudFilteringAndStatusWorkflow() throws Exception {
		Human alice = humanRepo.saveAndFlush(new Human(null, "Alice", "Wonder", Date.valueOf("1992-04-12"), HumanCategory.PARTNER));
		Human bob = humanRepo.saveAndFlush(new Human(null, "Bob", "Builder", Date.valueOf("1988-09-20"), HumanCategory.FRIEND));
		Vendor vendor = new Vendor();
		vendor.setName("LEGO Store");
		vendor = vendorRepo.saveAndFlush(vendor);

		// 1. Create Christmas gift idea via POST /gifts
		mockMvc.perform(post("/gifts")
						.with(csrf())
						.param("title", "LEGO Botanicals Orchid")
						.param("description", "Set 10311")
						.param("direction", "GIVEN")
						.param("humanId", alice.getId().toString())
						.param("occasion", "CHRISTMAS")
						.param("occasionYear", "2026")
						.param("occasionDate", "2026-12-24")
						.param("status", "IDEA")
						.param("price", "49.99")
						.param("budget", "60.00")
						.param("vendorId", vendor.getId().toString())
						.param("url", "https://www.lego.com/orchid")
						.param("notes", "Hide in closet"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/gifts"));

		// 2. Create a received birthday gift
		mockMvc.perform(post("/gifts")
						.with(csrf())
						.param("title", "Mechanical Keyboard")
						.param("direction", "RECEIVED")
						.param("humanId", bob.getId().toString())
						.param("occasion", "BIRTHDAY")
						.param("occasionYear", "2026")
						.param("status", "RECEIVED")
						.param("notes", "Loved it!"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/gifts"));

		entityManager.flush();
		entityManager.clear();

		assertEquals(2, giftRepo.count());
		Gift christmasGift = giftRepo.findByOccasionAndOccasionYear(GiftOccasion.CHRISTMAS, 2026).getFirst();
		assertNotNull(christmasGift.getId());
		assertEquals("LEGO Botanicals Orchid", christmasGift.getTitle());
		assertEquals(new BigDecimal("49.99"), christmasGift.getPrice());
		assertEquals(new BigDecimal("60.00"), christmasGift.getBudget());
		assertEquals(GiftStatus.IDEA, christmasGift.getStatus());

		// 3. Verify GET /gifts renders KPIs, edit data-* attributes, and both gifts
		mockMvc.perform(get("/gifts"))
				.andExpect(status().isOk())
				.andExpect(view().name("gifts"))
				.andExpect(model().attribute("openCount", 1L))
				.andExpect(model().attribute("receivedCount", 1L))
				.andExpect(model().attribute("totalSpend", new BigDecimal("49.99")))
				.andExpect(model().attribute("totalBudget", new BigDecimal("60.00")))
				.andExpect(content().string(containsString("LEGO Botanicals Orchid")))
				.andExpect(content().string(containsString("Mechanical Keyboard")))
				.andExpect(content().string(containsString("data-occasion-date=\"2026-12-24\"")));

		// 4. Verify filtering by occasion=CHRISTMAS & year=2026 excludes received birthday gift
		mockMvc.perform(get("/gifts")
						.param("occasion", "CHRISTMAS")
						.param("year", "2026"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("LEGO Botanicals Orchid")))
				.andExpect(content().string(not(containsString("Mechanical Keyboard"))));

		// 5. Quick status advance to BOUGHT sets purchaseDate automatically
		mockMvc.perform(post("/gifts/" + christmasGift.getId() + "/status")
						.with(csrf())
						.param("status", "BOUGHT"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/gifts"));

		entityManager.flush();
		entityManager.clear();

		Gift boughtGift = giftRepo.findById(christmasGift.getId()).orElseThrow();
		assertEquals(GiftStatus.BOUGHT, boughtGift.getStatus());
		assertNotNull(boughtGift.getPurchaseDate());

		// 6. Edit existing gift in place (must not duplicate)
		mockMvc.perform(post("/gifts")
						.with(csrf())
						.param("id", christmasGift.getId().toString())
						.param("title", "LEGO Botanicals Orchid Deluxe")
						.param("direction", "GIVEN")
						.param("humanId", alice.getId().toString())
						.param("occasion", "CHRISTMAS")
						.param("occasionYear", "2026")
						.param("status", "WRAPPED")
						.param("price", "54.50"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/gifts"));

		assertEquals(2, giftRepo.count());
		entityManager.clear();
		Gift updated = giftRepo.findById(christmasGift.getId()).orElseThrow();
		assertEquals("LEGO Botanicals Orchid Deluxe", updated.getTitle());
		assertEquals(GiftStatus.WRAPPED, updated.getStatus());
		assertEquals(new BigDecimal("54.50"), updated.getPrice());

		// 7. Delete gift
		mockMvc.perform(post("/gifts/" + christmasGift.getId() + "/delete").with(csrf()))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/gifts"));

		assertFalse(giftRepo.existsById(christmasGift.getId()));
		assertEquals(1, giftRepo.count());
	}

	@Test
	void testNavigationLinksAndMcpGiftTools() throws Exception {
		Human mom = humanRepo.saveAndFlush(new Human(null, "Clara", "Dietz", Date.valueOf("1965-03-10"), HumanCategory.FAMILY));

		// Navigation links on /human-management and /humans
		mockMvc.perform(get("/human-management"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("/gifts")));

		mockMvc.perform(get("/humans"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("/gifts?humanId=" + mom.getId())));

		// MCP tools create, list, and advance status
		Map<String, Object> created = mcpGiftTools.createGift(
				mom.getId(), "Espresso Cups", "MOTHERS_DAY", 2026, "GIVEN", "IDEA",
				new BigDecimal("35.00"), new BigDecimal("50.00"), null, "Porcelain set");
		assertEquals("Espresso Cups", created.get("title"));
		assertEquals("IDEA", created.get("status"));

		List<Map<String, Object>> queried = mcpGiftTools.getGifts("Clara", "MOTHERS_DAY", 2026, "IDEA", "GIVEN");
		assertEquals(1, queried.size());

		Map<String, Object> advanced = mcpGiftTools.updateGiftStatus((String) created.get("id"), "ORDERED");
		assertEquals("ORDERED", advanced.get("status"));
	}
}
