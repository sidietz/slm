package de.oberamsystems.slm.mcp;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.converter.StringToOffsetDateTimeConverter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.model.DiaryEntry;
import de.oberamsystems.slm.model.DiaryEntryRepository;
import de.oberamsystems.slm.model.Gratitude;
import de.oberamsystems.slm.model.GratitudeRepository;
import de.oberamsystems.slm.model.Habit;
import de.oberamsystems.slm.model.HabitEntry;
import de.oberamsystems.slm.model.HabitEntryRepository;
import de.oberamsystems.slm.model.HabitRepository;
import de.oberamsystems.slm.model.Mood;
import de.oberamsystems.slm.model.MoodRepository;
import de.oberamsystems.slm.service.LifeInsightsService;
import de.oberamsystems.slm.service.LifeInsightsService.LifeInsightsReport;

@Service
public class McpWellnessTools {

	@Autowired
	private HabitRepository habitRepo;

	@Autowired
	private HabitEntryRepository habitEntryRepo;

	@Autowired
	private MoodRepository moodRepo;

	@Autowired
	private LifeInsightsService lifeInsightsService;

	@Autowired
	private GratitudeRepository gratitudeRepo;

	@Autowired
	private DiaryEntryRepository diaryRepo;

	@Tool(description = "Retrieve all tracked habits sorted alphabetically by name with their last-done completion timestamp")
	public List<Map<String, Object>> getHabitsStatus() {
		List<Habit> habits = habitRepo.findAll().stream()
				.sorted(Comparator.comparing(h -> h.getName() != null ? h.getName() : "", String.CASE_INSENSITIVE_ORDER))
				.collect(Collectors.toList());
		List<Map<String, Object>> result = new ArrayList<>();

		for (Habit h : habits) {
			Map<String, Object> m = new HashMap<>();
			m.put("id", h.getId());
			m.put("name", h.getName());
			m.put("description", h.getDescription());

			List<HabitEntry> entries = h.getEntries();
			if (entries != null && !entries.isEmpty()) {
				entries.stream()
						.map(HabitEntry::getLastDone)
						.filter(d -> d != null)
						.max(OffsetDateTime::compareTo)
						.ifPresentOrElse(
								last -> m.put("lastDone", last.toString()),
								() -> m.put("lastDone", null)
						);
			} else {
				m.put("lastDone", null);
			}
			result.add(m);
		}

		return result;
	}

	@Tool(description = "Record a habit as completed")
	public Map<String, Object> recordHabitCompleted(
			@ToolParam(description = "Name or ID of the habit (e.g. 'Gym', 'Floss', '1')") String habitIdentifier,
			@ToolParam(description = "Completion timestamp in format YYYY-MM-DDTHH:mm (optional, defaults to now)", required = false) String timestampStr) {

		OffsetDateTime parsed = (timestampStr != null && !timestampStr.trim().isEmpty())
				? StringToOffsetDateTimeConverter.parse(timestampStr)
				: null;
		OffsetDateTime timestamp = parsed != null ? parsed : OffsetDateTime.now(TimeZoneConfig.getZoneId());

		Habit targetHabit = null;
		try {
			Long id = Long.parseLong(habitIdentifier);
			targetHabit = habitRepo.findById(id).orElse(null);
		} catch (NumberFormatException ignored) {
			// Identifier is not numeric; fall back to case-insensitive habit name lookup below.
		}

		if (targetHabit == null) {
			List<Habit> matches = habitRepo.findAll().stream()
					.filter(h -> h.getName() != null && h.getName().equalsIgnoreCase(habitIdentifier.trim()))
					.toList();
			if (!matches.isEmpty()) {
				targetHabit = matches.get(0);
			}
		}

		if (targetHabit == null) {
			throw new IllegalArgumentException("Habit not found matching: " + habitIdentifier);
		}

		HabitEntry entry = new HabitEntry();
		entry.setHabit(targetHabit);
		entry.setLastDone(timestamp);
		entry = habitEntryRepo.save(entry);

		Map<String, Object> res = new HashMap<>();
		res.put("entryId", entry.getId());
		res.put("habitName", targetHabit.getName());
		res.put("lastDone", entry.getLastDone().toString());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Log a daily mood rating with happiness, impetus/energy, and stress levels")
	public Map<String, Object> logDailyMood(
			@ToolParam(description = "Happiness score from 1 (lowest) to 5 (highest)") int happiness,
			@ToolParam(description = "Impetus / drive / energy score from 1 to 5") int impetus,
			@ToolParam(description = "Stress level from 1 (relaxed) to 5 (very stressed)") int stress,
			@ToolParam(description = "Date in format YYYY-MM-DD (optional, defaults to today)", required = false) String dateStr) {

		LocalDate date = (dateStr != null && !dateStr.trim().isEmpty()) ? LocalDate.parse(dateStr) : LocalDate.now(TimeZoneConfig.getZoneId());

		Mood mood = new Mood();
		mood.setDate(date);
		mood.setHappiness(happiness);
		mood.setImpetus(impetus);
		mood.setStress(stress);
		mood = moodRepo.save(mood);

		Map<String, Object> res = new HashMap<>();
		res.put("id", mood.getId());
		res.put("date", mood.getDate().toString());
		res.put("happiness", mood.getHappiness());
		res.put("impetus", mood.getImpetus());
		res.put("stress", mood.getStress());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Log a daily gratitude reflection note")
	public Map<String, Object> logGratitude(
			@ToolParam(description = "Description of what you are grateful for") String description,
			@ToolParam(description = "Date in format YYYY-MM-DD (optional, defaults to today)", required = false) String dateStr) {

		LocalDate date = (dateStr != null && !dateStr.trim().isEmpty()) ? LocalDate.parse(dateStr) : LocalDate.now(TimeZoneConfig.getZoneId());

		Gratitude gratitude = new Gratitude();
		gratitude.setDate(date);
		gratitude.setDescription(description);
		gratitude = gratitudeRepo.save(gratitude);

		Map<String, Object> res = new HashMap<>();
		res.put("id", gratitude.getId());
		res.put("date", gratitude.getDate().toString());
		res.put("description", gratitude.getDescription());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Create a new tracked habit in Simon's Life Manager")
	public Map<String, Object> createHabit(
			@ToolParam(description = "Name of the habit (e.g. 'Floss', 'Read 20 pages')") String name,
			@ToolParam(description = "Optional description of the habit", required = false) @Nullable String description) {

		Habit habit = new Habit();
		habit.setName(name.trim());
		if (description != null && !description.isBlank()) {
			habit.setDescription(description.trim());
		}
		habit = habitRepo.save(habit);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", habit.getId());
		res.put("name", habit.getName());
		res.put("description", habit.getDescription());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Retrieve recent daily mood ratings (happiness, impetus/energy, stress) sorted by most recent date first")
	public List<Map<String, Object>> getMoodHistory(
			@ToolParam(description = "Maximum number of mood entries to return (default 14)", required = false) @Nullable Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 14;
		return moodRepo.findAll(Sort.by(Sort.Direction.DESC, "date")).stream()
				.limit(max)
				.map(m -> {
					Map<String, Object> map = new LinkedHashMap<>();
					map.put("id", m.getId());
					map.put("date", m.getDate() != null ? m.getDate().toString() : null);
					map.put("happiness", m.getHappiness());
					map.put("impetus", m.getImpetus());
					map.put("stress", m.getStress());
					return map;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Retrieve recent daily gratitude reflection entries sorted by most recent date first")
	public List<Map<String, Object>> getRecentGratitudes(
			@ToolParam(description = "Maximum number of gratitude entries to return (default 14)", required = false) @Nullable Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 14;
		return gratitudeRepo.findAll(Sort.by(Sort.Direction.DESC, "date")).stream()
				.limit(max)
				.map(g -> {
					Map<String, Object> map = new LinkedHashMap<>();
					map.put("id", g.getId());
					map.put("date", g.getDate() != null ? g.getDate().toString() : null);
					map.put("description", g.getDescription());
					return map;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Retrieve recent personal diary entries sorted by most recent date first")
	public List<Map<String, Object>> getRecentDiaryEntries(
			@ToolParam(description = "Maximum number of diary entries to return (default 10)", required = false) @Nullable Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 10;
		return diaryRepo.findAll(Sort.by(Sort.Direction.DESC, "date")).stream()
				.limit(max)
				.map(d -> {
					Map<String, Object> map = new LinkedHashMap<>();
					map.put("id", d.getId());
					map.put("date", d.getDate() != null ? d.getDate().toString() : null);
					map.put("description", d.getDescription());
					return map;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Search personal diary entries by keyword (case-insensitive) sorted by most recent date first")
	public List<Map<String, Object>> searchDiaryEntries(
			@ToolParam(description = "Keyword or phrase to search in diary entries") String query,
			@ToolParam(description = "Maximum number of matching entries to return (default 10)", required = false) @Nullable Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 10;
		String needle = query.trim().toLowerCase(Locale.ROOT);
		return diaryRepo.findAll(Sort.by(Sort.Direction.DESC, "date")).stream()
				.filter(d -> d.getDescription() != null && d.getDescription().toLowerCase(Locale.ROOT).contains(needle))
				.limit(max)
				.map(d -> {
					Map<String, Object> map = new LinkedHashMap<>();
					map.put("id", d.getId());
					map.put("date", d.getDate() != null ? d.getDate().toString() : null);
					map.put("description", d.getDescription());
					return map;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Create a new personal diary entry")
	public Map<String, Object> createDiaryEntry(
			@ToolParam(description = "Diary entry text / reflection") String description,
			@ToolParam(description = "Date in format YYYY-MM-DD (optional, defaults to today)", required = false) @Nullable String dateStr) {

		LocalDate date = (dateStr != null && !dateStr.isBlank()) ? LocalDate.parse(dateStr.trim()) : LocalDate.now(TimeZoneConfig.getZoneId());
		DiaryEntry entry = new DiaryEntry(null, date, description.trim());
		entry = diaryRepo.save(entry);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", entry.getId());
		res.put("date", entry.getDate().toString());
		res.put("description", entry.getDescription());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Retrieve cross-domain Life Insights & Weekly/Monthly Review (Four Pillars hours, Net Focused Time delta, average sleep & mood, habit completion rate & streaks, savings rate, and statistical cross-domain correlations)")
	public Map<String, Object> getLifeInsights(
			@ToolParam(description = "Time range: 7D, 30D (default), 90D, YTD, or 1Y", required = false) @Nullable String range) {
		LifeInsightsReport rep = lifeInsightsService.buildInsights(range);
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("rangeKey", rep.rangeKey());
		out.put("rangeLabel", rep.rangeLabel());
		out.put("fromDate", rep.fromDate().toString());
		out.put("toDate", rep.toDate().toString());
		out.put("productivityHours", rep.productivityHours());
		out.put("productivityHoursDelta", rep.productivityHoursDelta());
		out.put("sportHours", rep.sportHours());
		out.put("sportSessionCount", rep.sportSessionCount());
		out.put("avgSleepHours", rep.avgSleepHours());
		out.put("avgSleepQuality", rep.avgSleepQuality());
		out.put("meditationHours", rep.meditationHours());
		out.put("gamingHours", rep.gamingHours());
		out.put("avgHappiness", rep.avgHappiness());
		out.put("avgImpetus", rep.avgImpetus());
		out.put("avgStress", rep.avgStress());
		out.put("habitCompletionRatePercent", rep.habitCompletionRatePercent());
		out.put("longestActiveHabitStreak", rep.longestActiveHabitStreak());
		out.put("topicsMasteredInPeriod", rep.topicsMasteredInPeriod());
		out.put("financeAvailable", rep.finance().available());
		if (rep.finance().available()) {
			out.put("savingsRatePercent", rep.finance().savingsRatePercent());
			out.put("netSavingsEur", rep.finance().netSavings());
		}
		out.put("correlations", rep.correlations().stream().map(c -> Map.of(
				"key", c.key(),
				"title", c.title(),
				"summary", c.summary(),
				"sampleSize", c.sampleSize(),
				"sufficientData", c.sufficientData(),
				"direction", c.direction())).toList());
		return out;
	}
}
