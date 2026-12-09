package de.oberamsystems.slm.mcp;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.converter.StringToOffsetDateTimeConverter;
import de.oberamsystems.slm.model.DateCategory;
import de.oberamsystems.slm.model.DateStatus;
import de.oberamsystems.slm.model.Human;
import de.oberamsystems.slm.model.HumanRepository;
import de.oberamsystems.slm.model.RomanticDate;
import de.oberamsystems.slm.model.RomanticDateRepository;

@Service
public class McpDateTools {

	private final RomanticDateRepository dateRepo;
	private final HumanRepository humanRepo;

	public McpDateTools(RomanticDateRepository dateRepo, HumanRepository humanRepo) {
		this.dateRepo = dateRepo;
		this.humanRepo = humanRepo;
	}

	@Tool(description = "List and filter romantic dates by contact name, status (IDEA, PLANNED, COMPLETED, CANCELLED), category (ACTIVITY, CINEMA, CLUB, COFFEE, CONCERT, COOKING_AT_HOME, DINNER, DRINKS, FESTIVAL, KARAOKE, LAKE, MUSEUM, NETFLIX, PICNIC, SAUNA, SHOPPING, SWIMMING_POOL, VACATION, WALK, WEEKEND_TRIP, WELLNESS, ZOO, OTHER), or year.")
	public List<Map<String, Object>> getDates(
			@ToolParam(description = "Optional case-insensitive substring of the contact's name", required = false) @Nullable String humanName,
			@ToolParam(description = "Optional status enum (IDEA, PLANNED, COMPLETED, CANCELLED)", required = false) @Nullable String status,
			@ToolParam(description = "Optional category enum (DINNER, COFFEE, WALK, PICNIC, SAUNA, ZOO, etc.)", required = false) @Nullable String category,
			@ToolParam(description = "Optional year (e.g. 2026)", required = false) @Nullable Integer year) {

		@Nullable DateStatus statusFilter = parseEnum(DateStatus.class, status);
		@Nullable DateCategory catFilter = parseEnum(DateCategory.class, category);
		@Nullable String nameFilter = (humanName != null && !humanName.isBlank()) ? humanName.trim().toLowerCase(Locale.ROOT) : null;

		return dateRepo.findAllByOrderByStartDesc().stream()
				.filter(d -> statusFilter == null || d.getStatus() == statusFilter)
				.filter(d -> catFilter == null || d.getCategory() == catFilter)
				.filter(d -> year == null || (d.getStart() != null && d.getStart().getYear() == year))
				.filter(d -> nameFilter == null || (d.getHuman() != null
						&& d.getHuman().getFullName().toLowerCase(Locale.ROOT).contains(nameFilter)))
				.map(this::toDto)
				.toList();
	}

	@Tool(description = "Log a romantic date or save a date idea for a contact (humanId). Differentiates significance (1-5) from rating (1-5 how well it went).")
	public Map<String, Object> createDate(
			@ToolParam(description = "Contact ID (Human.id)") Long humanId,
			@ToolParam(description = "Title of the date") String title,
			@ToolParam(description = "Start datetime ISO-8601 (e.g. 2026-12-08T19:00); defaults to now", required = false) @Nullable String start,
			@ToolParam(description = "Optional end datetime ISO-8601", required = false) @Nullable String end,
			@ToolParam(description = "Category enum (DINNER, COFFEE, WALK, PICNIC, SAUNA, ZOO, etc.)", required = false) @Nullable String category,
			@ToolParam(description = "Status enum (IDEA, PLANNED, COMPLETED, CANCELLED)", required = false) @Nullable String status,
			@ToolParam(description = "Significance 1-5 (1=casual coffee, 3=classic dinner, 5=milestone weekend trip/engagement)", required = false) @Nullable Integer significance,
			@ToolParam(description = "Optional venue/location", required = false) @Nullable String location,
			@ToolParam(description = "Optional cost in EUR", required = false) @Nullable BigDecimal cost,
			@ToolParam(description = "Optional rating 1-5 (how well the date went)", required = false) @Nullable Integer rating,
			@ToolParam(description = "Optional highlights", required = false) @Nullable String highlights,
			@ToolParam(description = "Optional notes", required = false) @Nullable String notes) {

		Human human = humanRepo.findById(humanId)
				.orElseThrow(() -> new IllegalArgumentException("Contact not found: " + humanId));

		@Nullable DateCategory cat = parseEnum(DateCategory.class, category);
		@Nullable DateStatus st = parseEnum(DateStatus.class, status);

		@Nullable OffsetDateTime startTime = (start != null && !start.isBlank())
				? StringToOffsetDateTimeConverter.parse(start)
				: OffsetDateTime.now(TimeZoneConfig.getZoneId()).truncatedTo(ChronoUnit.MINUTES);
		if (startTime == null) {
			startTime = OffsetDateTime.now(TimeZoneConfig.getZoneId()).truncatedTo(ChronoUnit.MINUTES);
		}
		@Nullable OffsetDateTime endTime = (end != null && !end.isBlank())
				? StringToOffsetDateTimeConverter.parse(end)
				: null;

		RomanticDate date = new RomanticDate();
		date.setHuman(human);
		date.setTitle(title.trim());
		date.setCategory(cat != null ? cat : DateCategory.OTHER);
		date.setStatus(st != null ? st : DateStatus.PLANNED);
		date.setStart(startTime);
		date.setEnd(endTime);
		date.setSignificance(clampScale(significance));
		date.setLocation(location);
		date.setCost(cost);
		date.setRating(clampScale(rating));
		date.setHighlights(highlights);
		date.setNotes(notes);

		return toDto(dateRepo.save(date));
	}

	@Tool(description = "Update the status of an existing romantic date by its UUID, optionally recording rating (1-5) and highlights.")
	public Map<String, Object> updateDateStatus(
			@ToolParam(description = "UUID of the date") String dateId,
			@ToolParam(description = "New status enum (IDEA, PLANNED, COMPLETED, CANCELLED)") String status,
			@ToolParam(description = "Optional rating 1-5", required = false) @Nullable Integer rating,
			@ToolParam(description = "Optional highlights", required = false) @Nullable String highlights) {

		UUID uuid = UUID.fromString(dateId.trim());
		RomanticDate date = dateRepo.findById(uuid)
				.orElseThrow(() -> new IllegalArgumentException("Date not found: " + dateId));
		date.setStatus(DateStatus.valueOf(status.trim().toUpperCase(Locale.ROOT)));
		if (rating != null) {
			date.setRating(clampScale(rating));
		}
		if (highlights != null && !highlights.isBlank()) {
			date.setHighlights(highlights.trim());
		}
		return toDto(dateRepo.save(date));
	}

	private Map<String, Object> toDto(RomanticDate d) {
		Map<String, Object> dto = new LinkedHashMap<>();
		dto.put("id", d.getId() != null ? d.getId().toString() : "");
		dto.put("title", d.getTitle());
		dto.put("contact", d.getHuman() != null ? d.getHuman().getFullName() : "");
		dto.put("category", d.getCategory().name());
		dto.put("status", d.getStatus().name());
		if (d.getStart() != null) {
			dto.put("start", d.getStart().toString());
		}
		if (d.getEnd() != null) {
			dto.put("end", d.getEnd().toString());
		}
		if (d.getSignificance() != null) {
			dto.put("significance", d.getSignificance());
		}
		if (d.getRating() != null) {
			dto.put("rating", d.getRating());
		}
		if (d.getLocation() != null) {
			dto.put("location", d.getLocation());
		}
		if (d.getCost() != null) {
			dto.put("cost", d.getCost());
		}
		if (d.getHighlights() != null) {
			dto.put("highlights", d.getHighlights());
		}
		return dto;
	}

	private static @Nullable Integer clampScale(@Nullable Integer value) {
		if (value == null || value < 1 || value > 5) {
			return null;
		}
		return value;
	}

	private static <E extends Enum<E>> @Nullable E parseEnum(Class<E> enumType, @Nullable String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		try {
			return Enum.valueOf(enumType, value.trim().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}
}
