package de.oberamsystems.slm.controller;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.converter.StringToOffsetDateTimeConverter;
import de.oberamsystems.slm.model.DateCategory;
import de.oberamsystems.slm.model.DateStatus;
import de.oberamsystems.slm.model.Human;
import de.oberamsystems.slm.model.HumanRepository;
import de.oberamsystems.slm.model.PointRepository;
import de.oberamsystems.slm.model.RomanticDate;
import de.oberamsystems.slm.model.RomanticDateRepository;
import de.oberamsystems.slm.util.DurationFormatter;

@Controller
public class RomanticDateController {

	@Autowired
	private RomanticDateRepository dateRepo;

	@Autowired
	private HumanRepository humanRepo;

	@Autowired
	private PointRepository pointRepo;

	@GetMapping("/dates")
	public String listDates(
			@RequestParam(required = false) @Nullable Long humanId,
			@RequestParam(required = false) @Nullable String status,
			@RequestParam(required = false) @Nullable String category,
			@RequestParam(required = false) @Nullable Integer year,
			Model model) {

		List<RomanticDate> allDates = dateRepo.findAllByOrderByStartDesc();

		@Nullable DateStatus statusFilter = parseEnum(DateStatus.class, status);
		@Nullable DateCategory catFilter = parseEnum(DateCategory.class, category);

		List<RomanticDate> filtered = allDates.stream()
				.filter(d -> humanId == null || (d.getHuman() != null && humanId.equals(d.getHuman().getId())))
				.filter(d -> statusFilter == null || d.getStatus() == statusFilter)
				.filter(d -> catFilter == null || d.getCategory() == catFilter)
				.filter(d -> year == null || (d.getStart() != null && d.getStart().getYear() == year))
				.toList();

		long plannedCount = filtered.stream()
				.filter(d -> d.getStatus() == DateStatus.PLANNED)
				.count();
		long ideaCount = filtered.stream()
				.filter(d -> d.getStatus() == DateStatus.IDEA)
				.count();

		double ratingSum = 0;
		int ratedCount = 0;
		Duration totalDuration = Duration.ZERO;
		BigDecimal totalCost = BigDecimal.ZERO;

		for (RomanticDate d : filtered) {
			if (d.getRating() != null && d.getRating() > 0) {
				ratingSum += d.getRating();
				ratedCount++;
			}
			if (d.getDuration() != null && !d.getDuration().isNegative()) {
				totalDuration = totalDuration.plus(d.getDuration());
			} else if (d.getStart() != null && d.getEnd() != null && !d.getEnd().isBefore(d.getStart())) {
				totalDuration = totalDuration.plus(Duration.between(d.getStart(), d.getEnd()));
			}
			if (d.getCost() != null && d.getStatus() != DateStatus.CANCELLED) {
				totalCost = totalCost.add(d.getCost());
			}
		}

		double avgRating = ratedCount > 0 ? (ratingSum / ratedCount) : 0.0;

		int currentYear = LocalDate.now(TimeZoneConfig.getZoneId()).getYear();
		List<Integer> distinctYears = new ArrayList<>(dateRepo.findDistinctYears());
		if (!distinctYears.contains(currentYear)) {
			distinctYears.add(currentYear);
			distinctYears.sort(Comparator.reverseOrder());
		}

		model.addAttribute("dates", filtered);
		model.addAttribute("humans", humanRepo.findAllOrderByLastnameAscFirstnameAsc());
		model.addAttribute("points", pointRepo.findAll(Sort.by(Sort.Direction.ASC, "name")));
		model.addAttribute("categories", DateCategory.values());
		model.addAttribute("statuses", DateStatus.values());
		model.addAttribute("distinctYears", distinctYears);

		model.addAttribute("selectedHumanId", humanId);
		model.addAttribute("selectedStatus", statusFilter != null ? statusFilter.name() : "ALL");
		model.addAttribute("selectedCategory", catFilter != null ? catFilter.name() : "ALL");
		model.addAttribute("selectedYear", year);

		model.addAttribute("totalDatesCount", filtered.size());
		model.addAttribute("plannedCount", plannedCount);
		model.addAttribute("ideaCount", ideaCount);
		model.addAttribute("avgRating", String.format(Locale.US, "%.1f", avgRating));
		model.addAttribute("totalDuration", DurationFormatter.format(totalDuration));
		model.addAttribute("totalCost", totalCost);

		return "dates";
	}

	@PostMapping("/dates")
	public String saveDate(
			@RequestParam(required = false) @Nullable UUID id,
			@RequestParam(required = false) @Nullable Long humanId,
			@RequestParam String title,
			@RequestParam(required = false) @Nullable Integer dateNumber,
			@RequestParam(required = false, defaultValue = "OTHER") DateCategory category,
			@RequestParam(required = false, defaultValue = "PLANNED") DateStatus status,
			@RequestParam(required = false) @Nullable String start,
			@RequestParam(required = false) @Nullable String end,
			@RequestParam(required = false) @Nullable String location,
			@RequestParam(required = false) @Nullable Long pointId,
			@RequestParam(required = false) @Nullable BigDecimal cost,
			@RequestParam(required = false) @Nullable Integer significance,
			@RequestParam(required = false) @Nullable Integer rating,
			@RequestParam(required = false) @Nullable String highlights,
			@RequestParam(required = false) @Nullable String notes,
			RedirectAttributes redirectAttributes) {

		String trimmedTitle = title != null ? title.trim() : "";
		if (trimmedTitle.isEmpty()) {
			redirectAttributes.addFlashAttribute("errorMessage", "Date title is required.");
			return "redirect:/dates";
		}

		@Nullable Human human = (humanId != null && humanId > 0) ? humanRepo.findById(humanId).orElse(null) : null;
		if (human == null) {
			redirectAttributes.addFlashAttribute("errorMessage", "Contact is required.");
			return "redirect:/dates";
		}

		@Nullable OffsetDateTime startTime = (start != null && !start.isBlank())
				? StringToOffsetDateTimeConverter.parse(start)
				: OffsetDateTime.now(TimeZoneConfig.getZoneId()).truncatedTo(ChronoUnit.MINUTES);
		if (startTime == null) {
			startTime = OffsetDateTime.now(TimeZoneConfig.getZoneId()).truncatedTo(ChronoUnit.MINUTES);
		}
		@Nullable OffsetDateTime endTime = (end != null && !end.isBlank())
				? StringToOffsetDateTimeConverter.parse(end)
				: null;

		RomanticDate date = (id != null) ? dateRepo.findById(id).orElseGet(RomanticDate::new) : new RomanticDate();
		date.setHuman(human);
		date.setTitle(trimmedTitle);
		date.setDateNumber(dateNumber);
		date.setCategory(category != null ? category : DateCategory.OTHER);
		date.setStatus(status != null ? status : DateStatus.PLANNED);
		date.setStart(startTime);
		date.setEnd(endTime);
		date.setLocation(trimToNull(location));

		if (pointId != null && pointId > 0) {
			date.setPoint(pointRepo.findById(pointId).orElse(null));
		} else {
			date.setPoint(null);
		}

		date.setCost(cost);
		date.setSignificance(clampScale(significance));
		date.setRating(clampScale(rating));
		date.setHighlights(trimToNull(highlights));
		date.setNotes(trimToNull(notes));

		dateRepo.save(date);
		redirectAttributes.addFlashAttribute("successMessage", "Date saved successfully.");
		return "redirect:/dates";
	}

	@PostMapping("/dates/{id}/status")
	public String updateDateStatus(
			@PathVariable UUID id,
			@RequestParam DateStatus status,
			RedirectAttributes redirectAttributes) {
		dateRepo.findById(id).ifPresent(d -> {
			d.setStatus(status);
			dateRepo.save(d);
			redirectAttributes.addFlashAttribute("successMessage",
					"Updated \"" + d.getTitle() + "\" to " + status.getDisplayName() + ".");
		});
		return "redirect:/dates";
	}

	@PostMapping("/dates/{id}/delete")
	public String deleteDate(@PathVariable UUID id, RedirectAttributes redirectAttributes) {
		if (dateRepo.existsById(id)) {
			dateRepo.deleteById(id);
			redirectAttributes.addFlashAttribute("successMessage", "Date deleted.");
		}
		return "redirect:/dates";
	}

	private static @Nullable Integer clampScale(@Nullable Integer value) {
		if (value == null) {
			return null;
		}
		if (value < 1 || value > 5) {
			return null;
		}
		return value;
	}

	private static <E extends Enum<E>> @Nullable E parseEnum(Class<E> enumType, @Nullable String value) {
		if (value == null || value.isBlank() || "ALL".equalsIgnoreCase(value.trim())) {
			return null;
		}
		try {
			return Enum.valueOf(enumType, value.trim().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static @Nullable String trimToNull(@Nullable String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}
}
