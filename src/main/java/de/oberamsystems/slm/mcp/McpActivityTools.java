package de.oberamsystems.slm.mcp;

import java.time.OffsetDateTime;
import java.util.Comparator;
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

import de.oberamsystems.slm.converter.StringToOffsetDateTimeConverter;
import de.oberamsystems.slm.model.Activity;
import de.oberamsystems.slm.model.ActivityRepository;
import de.oberamsystems.slm.model.ActivityType;
import de.oberamsystems.slm.model.ActivityTypeRepository;
import de.oberamsystems.slm.service.GlobalSearchService;
import de.oberamsystems.slm.service.GlobalSearchService.SearchResponse;

@Service
public class McpActivityTools {

	@Autowired
	private ActivityRepository activityRepo;

	@Autowired
	private ActivityTypeRepository activityTypeRepo;

	@Autowired
	private GlobalSearchService globalSearchService;

	@Tool(description = "List all registered general activity types sorted alphabetically by name")
	public List<Map<String, Object>> listActivityTypes() {
		return activityTypeRepo.findAll().stream()
				.sorted(Comparator.comparing(ActivityType::getName, String.CASE_INSENSITIVE_ORDER))
				.map(t -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", t.getId());
					m.put("name", t.getName());
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Retrieve recent general activities ordered by most recent start time first")
	public List<Map<String, Object>> getRecentActivities(
			@ToolParam(description = "Maximum number of activities to return (default 20)", required = false) @Nullable Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 20;
		return activityRepo.findAll(Sort.by(Sort.Direction.DESC, "start")).stream()
				.limit(max)
				.map(a -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", a.getId());
					m.put("title", a.getTitle());
					m.put("activityType", a.getType() != null ? a.getType().getName() : null);
					m.put("location", a.getLocation());
					m.put("start", a.getStart() != null ? a.getStart().toString() : null);
					m.put("end", a.getEnd() != null ? a.getEnd().toString() : null);
					m.put("durationMinutes", a.getDuration() != null ? a.getDuration().toMinutes() : null);
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Log a general activity with title, activity type, start/end times, and optional location")
	public Map<String, Object> logActivity(
			@ToolParam(description = "Activity title") String title,
			@ToolParam(description = "Start time in format YYYY-MM-DDTHH:mm") String startStr,
			@ToolParam(description = "End time in format YYYY-MM-DDTHH:mm") String endStr,
			@ToolParam(description = "ActivityType ID (use listActivityTypes to look up)", required = false) @Nullable Long activityTypeId,
			@ToolParam(description = "ActivityType name (matched case-insensitively if activityTypeId is omitted)", required = false) @Nullable String activityTypeName,
			@ToolParam(description = "Optional location", required = false) @Nullable String location) {

		ActivityType type = resolveActivityType(activityTypeId, activityTypeName);
		OffsetDateTime start = StringToOffsetDateTimeConverter.parse(startStr);
		OffsetDateTime end = StringToOffsetDateTimeConverter.parse(endStr);
		if (start == null || end == null) {
			throw new IllegalArgumentException("Invalid start or end datetime: " + startStr + ", " + endStr);
		}

		Activity activity = new Activity(null, type, title.trim(), location, start, end, null);
		activity = activityRepo.save(activity);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", activity.getId());
		res.put("title", activity.getTitle());
		res.put("activityType", type.getName());
		res.put("location", activity.getLocation());
		res.put("start", activity.getStart().toString());
		res.put("end", activity.getEnd().toString());
		res.put("status", "SUCCESS");
		return res;
	}

	private ActivityType resolveActivityType(@Nullable Long activityTypeId, @Nullable String activityTypeName) {
		if (activityTypeId != null) {
			return activityTypeRepo.findById(activityTypeId)
					.orElseThrow(() -> new IllegalArgumentException("ActivityType not found with ID: " + activityTypeId));
		}
		if (activityTypeName != null && !activityTypeName.isBlank()) {
			String needle = activityTypeName.trim();
			return activityTypeRepo.findAll().stream()
					.filter(t -> t.getName().equalsIgnoreCase(needle))
					.findFirst()
					.or(() -> activityTypeRepo.findAll().stream()
							.filter(t -> t.getName().toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT)))
							.findFirst())
					.orElseThrow(() -> new IllegalArgumentException("ActivityType not found with name: " + activityTypeName));
		}
		throw new IllegalArgumentException("Either activityTypeId or activityTypeName must be provided");
	}

	@Tool(description = "Universal cross-domain search across SLM: Humans, University Courses, Lecture Notes, Learning Plans & Topics, Books, Contracts, Accounting Transactions, and Nextcloud CalDAV Events/Tasks")
	public Map<String, Object> universalSearch(
			@ToolParam(description = "Search query string (at least 2 characters)") String query,
			@ToolParam(description = "Maximum hits per domain category (default 5)", required = false) @Nullable Integer limitPerCategory) {
		int limit = (limitPerCategory != null && limitPerCategory > 0) ? limitPerCategory : 5;
		SearchResponse resp = globalSearchService.search(query, limit);
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("query", resp.query());
		out.put("totalCount", resp.totalCount());
		out.put("groups", resp.groups().stream().map(g -> Map.of(
				"category", g.category(),
				"items", g.items().stream().map(i -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("title", i.title());
					m.put("subtitle", i.subtitle());
					m.put("url", i.url());
					m.put("badge", i.badge());
					return m;
				}).toList())).toList());
		return out;
	}
}
