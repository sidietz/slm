package de.oberamsystems.slm.mcp;

import java.sql.Date;
import java.time.LocalDate;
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

import de.oberamsystems.slm.model.Human;
import de.oberamsystems.slm.model.HumanCategory;
import de.oberamsystems.slm.model.HumanRepository;
import de.oberamsystems.slm.model.Selfie;
import de.oberamsystems.slm.model.SelfieRepository;

@Service
public class McpHumanTools {

	@Autowired
	private HumanRepository humanRepo;

	@Autowired
	private SelfieRepository selfieRepo;

	@Tool(description = "List or search contacts (humans) sorted alphabetically by last name then first name. Use this to resolve humanId/contactId before creating life events, gifts, or romantic dates.")
	public List<Map<String, Object>> listHumans(
			@ToolParam(description = "Optional category filter: PARTNER, EX_PARTNER, FAMILY, RELATIVE, FRIEND, FORMER_FRIEND, FRIEND_OF_FRIEND, ACQUAINTANCE, NEIGHBOR, COLLEAGUE, BUSINESS_CONTACT, CLASSMATE, TEACHER, LECTURER, CLUB_MEMBER, POLITICIAN, CELEBRITY, HISTORICAL, OTHER", required = false) @Nullable String category,
			@ToolParam(description = "Optional name search substring (matches first name or last name case-insensitively)", required = false) @Nullable String search) {

		List<Human> humans;
		if (category != null && !category.isBlank()) {
			HumanCategory cat = HumanCategory.valueOf(category.trim().toUpperCase(Locale.ROOT));
			humans = humanRepo.findByCategoryOrderByLastnameAscFirstnameAsc(cat);
		} else {
			humans = humanRepo.findAllOrderByLastnameAscFirstnameAsc();
		}

		if (search != null && !search.isBlank()) {
			String needle = search.trim().toLowerCase(Locale.ROOT);
			humans = humans.stream()
					.filter(h -> h.getFullName().toLowerCase(Locale.ROOT).contains(needle))
					.collect(Collectors.toList());
		}

		return humans.stream().map(this::toMap).collect(Collectors.toList());
	}

	@Tool(description = "Create a new contact (human) in Simon's Life Manager.")
	public Map<String, Object> createHuman(
			@ToolParam(description = "First name") String firstname,
			@ToolParam(description = "Last name") String lastname,
			@ToolParam(description = "Birthday in format YYYY-MM-DD") String birthdayStr,
			@ToolParam(description = "Category: PARTNER, EX_PARTNER, FAMILY, RELATIVE, FRIEND, FORMER_FRIEND, FRIEND_OF_FRIEND, ACQUAINTANCE, NEIGHBOR, COLLEAGUE, BUSINESS_CONTACT, CLASSMATE, TEACHER, LECTURER, CLUB_MEMBER, POLITICIAN, CELEBRITY, HISTORICAL, OTHER") String category,
			@ToolParam(description = "Optional death date in format YYYY-MM-DD", required = false) @Nullable String deathDateStr) {

		HumanCategory cat = HumanCategory.valueOf(category.trim().toUpperCase(Locale.ROOT));
		Date birthday = Date.valueOf(LocalDate.parse(birthdayStr.trim()));

		Human human = new Human(null, firstname.trim(), lastname.trim(), birthday, cat);
		if (deathDateStr != null && !deathDateStr.isBlank()) {
			human.setDeathDate(Date.valueOf(LocalDate.parse(deathDateStr.trim())));
		}

		human = humanRepo.save(human);
		Map<String, Object> res = toMap(human);
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "List recent selfie metadata entries (read-only) ordered by capture date descending")
	public List<Map<String, Object>> listSelfies(
			@ToolParam(description = "Maximum number of selfie entries to return (default 20)", required = false) @Nullable Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 20;
		return selfieRepo.findAll(Sort.by(Sort.Direction.DESC, "date")).stream()
				.limit(max)
				.map(s -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", s.getId());
					m.put("date", s.getDate() != null ? s.getDate().toString() : null);
					m.put("location", s.getLocation());
					return m;
				})
				.collect(Collectors.toList());
	}

	private Map<String, Object> toMap(Human h) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", h.getId());
		m.put("firstname", h.getFirstname());
		m.put("lastname", h.getLastname());
		m.put("fullName", h.getFullName());
		m.put("category", h.getCategory() != null ? h.getCategory().name() : null);
		m.put("birthday", h.getBirthday() != null ? h.getBirthday().toString() : null);
		m.put("deathDate", h.getDeathDate() != null ? h.getDeathDate().toString() : null);
		m.put("age", h.getAge());
		m.put("daysUntilBirthday", h.getDaysUntilBirthday());
		return m;
	}
}
