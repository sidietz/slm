package de.oberamsystems.slm.mcp;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.converter.StringToOffsetDateTimeConverter;
import de.oberamsystems.slm.model.CalendarEvent;
import de.oberamsystems.slm.model.CalendarEventRepository;

@Service
public class McpCalendarTools {

	@Autowired
	private CalendarEventRepository calendarEventRepo;

	@Tool(description = "Retrieve calendar events ordered by start time descending, optionally restricted to upcoming events within the next N days")
	public List<Map<String, Object>> getCalendarEvents(
			@ToolParam(description = "Optional: if set, return only upcoming events within the next N days", required = false) @Nullable Integer upcomingDays,
			@ToolParam(description = "Maximum number of events to return (default 20)", required = false) @Nullable Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 20;
		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		OffsetDateTime cutoff = (upcomingDays != null && upcomingDays > 0) ? now.plusDays(upcomingDays) : null;

		return calendarEventRepo.findAll(Sort.by(Sort.Direction.DESC, "start")).stream()
				.filter(e -> cutoff == null || (e.getStart() != null && !e.getStart().isBefore(now) && !e.getStart().isAfter(cutoff)))
				.limit(max)
				.map(e -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", e.getId());
					m.put("title", e.getTitle());
					m.put("description", e.getDescription());
					m.put("start", e.getStart() != null ? e.getStart().toString() : null);
					m.put("end", e.getEnd() != null ? e.getEnd().toString() : null);
					m.put("durationMinutes", e.getDuration() != null ? e.getDuration().toMinutes() : null);
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Create a new calendar event with title, start time, end time, and optional description")
	public Map<String, Object> createCalendarEvent(
			@ToolParam(description = "Event title") String title,
			@ToolParam(description = "Start time in format YYYY-MM-DDTHH:mm") String startStr,
			@ToolParam(description = "End time in format YYYY-MM-DDTHH:mm") String endStr,
			@ToolParam(description = "Optional event description or details", required = false) @Nullable String description) {

		OffsetDateTime start = StringToOffsetDateTimeConverter.parse(startStr);
		OffsetDateTime end = StringToOffsetDateTimeConverter.parse(endStr);
		if (start == null || end == null) {
			throw new IllegalArgumentException("Invalid start or end datetime: " + startStr + ", " + endStr);
		}

		CalendarEvent event = new CalendarEvent(null, title.trim(), description, start, end);
		event = calendarEventRepo.save(event);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", event.getId());
		res.put("title", event.getTitle());
		res.put("start", event.getStart().toString());
		res.put("end", event.getEnd().toString());
		res.put("status", "SUCCESS");
		return res;
	}
}
