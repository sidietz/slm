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
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.mcp.McpHumanTools;
import de.oberamsystems.slm.mcp.McpSessionTools;
import de.oberamsystems.slm.mcp.McpVehicleTools;
import de.oberamsystems.slm.mcp.McpWellnessTools;
import de.oberamsystems.slm.model.Game;
import de.oberamsystems.slm.model.GameRepository;
import de.oberamsystems.slm.model.LearningItem;
import de.oberamsystems.slm.model.LearningItemRepository;
import de.oberamsystems.slm.model.Publisher;
import de.oberamsystems.slm.model.PublisherRepository;
import de.oberamsystems.slm.model.SportType;
import de.oberamsystems.slm.model.SportTypeRepository;
import de.oberamsystems.slm.model.Studio;
import de.oberamsystems.slm.model.StudioRepository;

@Transactional
public class McpPhase1ToolsIT extends AbstractIntegrationTest {

	@Autowired
	private ToolCallbackProvider slmMcpToolCallbackProvider;

	@Autowired
	private McpHumanTools humanTools;

	@Autowired
	private McpWellnessTools wellnessTools;

	@Autowired
	private McpSessionTools sessionTools;

	@Autowired
	private McpVehicleTools vehicleTools;

	@Autowired
	private SportTypeRepository sportTypeRepo;

	@Autowired
	private LearningItemRepository learningItemRepo;

	@Autowired
	private GameRepository gameRepo;

	@Autowired
	private PublisherRepository publisherRepo;

	@Autowired
	private StudioRepository studioRepo;

	@Test
	void mcpServerRegistersDroneHumanVehicleWellnessAndSessionTools() {
		Set<String> toolNames = Arrays.stream(slmMcpToolCallbackProvider.getToolCallbacks())
				.map(tc -> tc.getToolDefinition().name())
				.collect(Collectors.toSet());

		assertTrue(toolNames.contains("listDrones"), "McpDroneTools must be registered in McpServerConfig");
		assertTrue(toolNames.contains("listHumans"), "McpHumanTools must be registered in McpServerConfig");
		assertTrue(toolNames.contains("listCars"), "listCars must be registered");
		assertTrue(toolNames.contains("logCarTrip"), "logCarTrip must be registered");
		assertTrue(toolNames.contains("createDiaryEntry"), "createDiaryEntry must be registered");
		assertTrue(toolNames.contains("getMoodHistory"), "getMoodHistory must be registered");
		assertTrue(toolNames.contains("logSportSession"), "logSportSession must be registered");
		assertTrue(toolNames.contains("logMeditationSession"), "logMeditationSession must be registered");
		assertTrue(toolNames.contains("logLearningSession"), "logLearningSession must be registered");
		assertTrue(toolNames.contains("logGamingSession"), "logGamingSession must be registered");
		assertTrue(toolNames.size() >= 60, "Expected at least 60 registered MCP tools, got " + toolNames.size());
	}

	@Test
	void humanToolsCreateListSortAndFilter() {
		humanTools.createHuman("Zoe", "Zimmermann", "1992-03-15", "COLLEAGUE", null);
		humanTools.createHuman("Anna", "Bauer", "1990-07-20", "COLLEAGUE", null);

		List<Map<String, Object>> colleagues = humanTools.listHumans("COLLEAGUE", null);
		assertTrue(colleagues.size() >= 2);
		int bauerIdx = -1;
		int zimmermannIdx = -1;
		for (int i = 0; i < colleagues.size(); i++) {
			if ("Bauer".equals(colleagues.get(i).get("lastname"))) bauerIdx = i;
			if ("Zimmermann".equals(colleagues.get(i).get("lastname"))) zimmermannIdx = i;
		}
		assertTrue(bauerIdx >= 0 && zimmermannIdx >= 0 && bauerIdx < zimmermannIdx,
				"Humans should be sorted lastname ASC");

		List<Map<String, Object>> filtered = humanTools.listHumans(null, "zimmermann");
		assertFalse(filtered.isEmpty());
		assertEquals("Zoe Zimmermann", filtered.get(0).get("fullName"));
	}

	@Test
	void wellnessToolsSupportHabitsSortingMoodHistoryGratitudesAndDiary() {
		wellnessTools.createHabit("Yoga", "Morning stretch");
		wellnessTools.createHabit("Apple a day", "Nutrition");

		List<Map<String, Object>> habits = wellnessTools.getHabitsStatus();
		int appleIdx = -1;
		int yogaIdx = -1;
		for (int i = 0; i < habits.size(); i++) {
			if ("Apple a day".equals(habits.get(i).get("name"))) appleIdx = i;
			if ("Yoga".equals(habits.get(i).get("name"))) yogaIdx = i;
		}
		assertTrue(appleIdx >= 0 && yogaIdx >= 0 && appleIdx < yogaIdx, "Habits must be sorted alphabetically ASC");

		wellnessTools.logDailyMood(5, 4, 2, "2026-12-11");
		List<Map<String, Object>> moods = wellnessTools.getMoodHistory(5);
		assertFalse(moods.isEmpty());
		assertEquals(5, moods.get(0).get("happiness"));

		wellnessTools.logGratitude("Sunny winter walk", "2026-12-11");
		List<Map<String, Object>> gratitudes = wellnessTools.getRecentGratitudes(5);
		assertFalse(gratitudes.isEmpty());
		assertEquals("Sunny winter walk", gratitudes.get(0).get("description"));

		wellnessTools.createDiaryEntry("Implemented comprehensive MCP tooling for SLM.", "2026-12-11");
		List<Map<String, Object>> recentDiary = wellnessTools.getRecentDiaryEntries(5);
		assertFalse(recentDiary.isEmpty());
		List<Map<String, Object>> searchDiary = wellnessTools.searchDiaryEntries("comprehensive mcp", 5);
		assertFalse(searchDiary.isEmpty());
	}

	@Test
	void sessionToolsLogSportMeditationLearningGamingAndEmployer() {
		Map<String, Object> emp = sessionTools.createEmployer("Test Client AG");
		assertEquals("SUCCESS", emp.get("status"));
		assertNotNull(emp.get("id"));

		SportType running = sportTypeRepo.save(new SportType(null, "Trail Running"));
		assertFalse(sessionTools.listSportTypes().isEmpty());
		Map<String, Object> sport = sessionTools.logSportSession(
				"2026-12-11T07:00", "2026-12-11T07:45", running.getId(), null, 0, 5, "5km tempo", null);
		assertEquals("SUCCESS", sport.get("status"));
		assertEquals("Trail Running", sport.get("sportType"));

		Map<String, Object> meditation = sessionTools.logMeditationSession(
				"2026-12-11T07:50", "2026-12-11T08:05", 0, 5, "Breathwork", null);
		assertEquals("SUCCESS", meditation.get("status"));
		assertEquals(15L, meditation.get("durationMinutes"));

		LearningItem item = new LearningItem();
		item.setTitle("Spring AI Deep Dive");
		item = learningItemRepo.save(item);
		assertFalse(sessionTools.listLearningItems().isEmpty());
		Map<String, Object> learning = sessionTools.logLearningSession(
				"2026-12-11T18:00", "2026-12-11T19:00", item.getId(), 2, 0, 4, "Finished chapters 1-2", null);
		assertEquals("SUCCESS", learning.get("status"));
		assertEquals("Spring AI Deep Dive", learning.get("learningItem"));

		Publisher pub = new Publisher();
		pub.setName("Wube Publishing");
		pub = publisherRepo.save(pub);
		Studio studio = new Studio();
		studio.setName("Wube Software");
		studio = studioRepo.save(studio);
		Game game = new Game();
		game.setTitle("Factorio");
		game.setPublisher(pub);
		game.setStudio(studio);
		game = gameRepo.save(game);
		assertFalse(sessionTools.listGames().isEmpty());
		Map<String, Object> gaming = sessionTools.logGamingSession(
				"2026-12-11T20:00", "2026-12-11T21:30", game.getId(), null, null, "Solo", 0, 5, "Built green circuits", null);
		assertEquals("SUCCESS", gaming.get("status"));
		assertEquals("Factorio", gaming.get("game"));

		assertNotNull(vehicleTools.listCars());
		assertNotNull(vehicleTools.listRoutes());
		assertNotNull(vehicleTools.getCarTrips(null, 5));
	}
}
