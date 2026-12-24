package de.oberamsystems.slm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.mcp.McpActivityTools;
import de.oberamsystems.slm.mcp.McpBookTools;
import de.oberamsystems.slm.mcp.McpCalendarTools;
import de.oberamsystems.slm.mcp.McpSpendTools;
import de.oberamsystems.slm.mcp.McpTransitTools;
import de.oberamsystems.slm.model.ActivityType;
import de.oberamsystems.slm.model.ActivityTypeRepository;
import de.oberamsystems.slm.model.Author;
import de.oberamsystems.slm.model.AuthorRepository;
import de.oberamsystems.slm.model.Press;
import de.oberamsystems.slm.model.PressRepository;
import de.oberamsystems.slm.model.TrainLine;
import de.oberamsystems.slm.model.TrainLineRepository;
import de.oberamsystems.slm.model.TrainStation2;
import de.oberamsystems.slm.model.TrainStation2Repository;

@Transactional
public class McpPhase2ToolsIT extends AbstractIntegrationTest {

	@Autowired
	private ToolCallbackProvider slmMcpToolCallbackProvider;

	@Autowired
	private McpSpendTools spendTools;

	@Autowired
	private McpBookTools bookTools;

	@Autowired
	private McpTransitTools transitTools;

	@Autowired
	private McpCalendarTools calendarTools;

	@Autowired
	private McpActivityTools activityTools;

	@Autowired
	private TrainLineRepository trainLineRepo;

	@Autowired
	private TrainStation2Repository trainStationRepo;

	@Autowired
	private ActivityTypeRepository activityTypeRepo;

	@Autowired
	private AuthorRepository authorRepo;

	@Autowired
	private PressRepository pressRepo;

	@Test
	void mcpServerRegistersAllPhase2Tools() {
		Set<String> toolNames = Arrays.stream(slmMcpToolCallbackProvider.getToolCallbacks())
				.map(tc -> tc.getToolDefinition().name())
				.collect(Collectors.toSet());

		assertTrue(toolNames.contains("logPurchase"));
		assertTrue(toolNames.contains("listContracts"));
		assertTrue(toolNames.contains("addBook"));
		assertTrue(toolNames.contains("logReadingSession"));
		assertTrue(toolNames.contains("logTrainTrip"));
		assertTrue(toolNames.contains("createCalendarEvent"));
		assertTrue(toolNames.contains("logActivity"));
		assertTrue(toolNames.size() >= 82, "Expected at least 82 registered MCP tools, got " + toolNames.size());
	}

	@Test
	void spendToolsManageVendorsPurchasesContractorsAndContracts() {
		Map<String, Object> vendor = spendTools.createVendor("Test Electronics Store");
		assertEquals("SUCCESS", vendor.get("status"));
		assertFalse(spendTools.listVendors().isEmpty());

		Map<String, Object> purchase = spendTools.logPurchase("USB-C Dock", 89.99, null, "Test Electronics Store", "2026-12-11");
		assertEquals("SUCCESS", purchase.get("status"));
		List<Map<String, Object>> found = spendTools.getPurchases(null, "usb-c", 5);
		assertFalse(found.isEmpty());
		assertEquals("USB-C Dock", found.get(0).get("title"));

		Map<String, Object> contractor = spendTools.createContractor("Test Fiber GmbH");
		assertEquals("SUCCESS", contractor.get("status"));
		assertFalse(spendTools.listContractors().isEmpty());

		Map<String, Object> contract = spendTools.createContract(
				"Fiber 500", 49.95, "2026-01-01", "2027-12-31", null, "Test Fiber GmbH", true, 1, null);
		assertEquals("SUCCESS", contract.get("status"));
		assertFalse(spendTools.listContracts(true).isEmpty());
	}

	@Test
	void bookToolsManageLibraryAndReadingSessions() {
		Author author = new Author();
		author.setFirstname("Joshua");
		author.setLastname("Bloch");
		author = authorRepo.save(author);

		Press press = new Press();
		press.setName("Addison-Wesley");
		press.setHq("Boston");
		press = pressRepo.save(press);

		assertFalse(bookTools.listAuthors().isEmpty());
		assertFalse(bookTools.listPresses().isEmpty());

		Map<String, Object> book = bookTools.addBook(
				"9780134685991", "Effective Java", 416, 45.0, null, author.getId(), press.getId(), "NONFICTION", "SCIENCE", "2026-12-01");
		assertEquals("SUCCESS", book.get("status"));

		List<Map<String, Object>> books = bookTools.listBooks("effective", "NONFICTION");
		assertEquals(1, books.size());
		assertEquals("Effective Java", books.get(0).get("title"));

		Map<String, Object> rs = bookTools.logReadingSession(
				"2026-12-11T21:00", "2026-12-11T21:45", null, "Effective Java", 10, 40, 0, 5, "Item 1-5", null);
		assertEquals("SUCCESS", rs.get("status"));
		assertEquals(30, rs.get("pagesRead"));
	}

	@Test
	void transitCalendarAndActivityToolsWorkEndToEnd() {
		TrainStation2 s1 = trainStationRepo.save(new TrainStation2("MH", "München Hbf"));
		TrainStation2 s2 = trainStationRepo.save(new TrainStation2("MFHT", "Flughafen München"));
		TrainLine line = new TrainLine(null, "S8", "Airport Line", Set.of(s1, s2));
		line = trainLineRepo.save(line);

		assertFalse(transitTools.listTrainLines().isEmpty());
		List<Map<String, Object>> lineStations = transitTools.listTrainStations(line.getId());
		assertEquals(2, lineStations.size());

		Map<String, Object> trip = transitTools.logTrainTrip(
				"2026-12-11T08:00", "2026-12-11T08:40", line.getId(), null, s1.getId(), s2.getId());
		assertEquals("SUCCESS", trip.get("status"));
		assertFalse(transitTools.getTrainTrips(5).isEmpty());

		Map<String, Object> event = calendarTools.createCalendarEvent(
				"Dentist Checkup", "2026-12-15T10:00", "2026-12-15T10:45", "Annual checkup");
		assertEquals("SUCCESS", event.get("status"));
		assertFalse(calendarTools.getCalendarEvents(null, 5).isEmpty());

		ActivityType at = activityTypeRepo.save(new ActivityType(null, "Errands"));
		assertFalse(activityTools.listActivityTypes().isEmpty());
		Map<String, Object> act = activityTools.logActivity(
				"Grocery shopping", "2026-12-11T17:00", "2026-12-11T17:45", at.getId(), null, "Downtown");
		assertEquals("SUCCESS", act.get("status"));
		assertNotNull(activityTools.getRecentActivities(5));
	}
}
