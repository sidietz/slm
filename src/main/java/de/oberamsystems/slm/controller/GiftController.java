package de.oberamsystems.slm.controller;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.Gift;
import de.oberamsystems.slm.model.GiftAccountMapping;
import de.oberamsystems.slm.model.GiftDirection;
import de.oberamsystems.slm.model.GiftOccasion;
import de.oberamsystems.slm.model.GiftRepository;
import de.oberamsystems.slm.model.GiftStatus;
import de.oberamsystems.slm.model.Human;
import de.oberamsystems.slm.model.HumanEvent;
import de.oberamsystems.slm.model.HumanEventRepository;
import de.oberamsystems.slm.model.HumanRepository;
import de.oberamsystems.slm.model.VendorRepository;
import de.oberamsystems.slm.service.GiftAccountingService;

@Controller
public class GiftController {

	@Autowired
	private GiftRepository giftRepo;

	@Autowired
	private HumanRepository humanRepo;

	@Autowired
	private HumanEventRepository humanEventRepo;

	@Autowired
	private VendorRepository vendorRepo;

	@Autowired
	private GiftAccountingService giftAccountingService;

	@GetMapping("/gifts")
	public String listGifts(
			@RequestParam(required = false) @Nullable String direction,
			@RequestParam(required = false) @Nullable String occasion,
			@RequestParam(required = false) @Nullable Integer year,
			@RequestParam(required = false) @Nullable String status,
			@RequestParam(required = false) @Nullable Long humanId,
			Model model) {

		List<Gift> allGifts = giftRepo.findAllOrdered();

		@Nullable GiftDirection dirFilter = parseEnum(GiftDirection.class, direction);
		@Nullable GiftOccasion occFilter = parseEnum(GiftOccasion.class, occasion);
		@Nullable GiftStatus statusFilter = parseEnum(GiftStatus.class, status);

		List<Gift> filtered = allGifts.stream()
				.filter(g -> dirFilter == null || g.getDirection() == dirFilter)
				.filter(g -> occFilter == null || g.getOccasion() == occFilter)
				.filter(g -> year == null || (g.getOccasionYear() != null && g.getOccasionYear().equals(year)))
				.filter(g -> statusFilter == null || g.getStatus() == statusFilter)
				.filter(g -> humanId == null || (g.getHuman() != null && humanId.equals(g.getHuman().getId())))
				.toList();

		long openCount = filtered.stream()
				.filter(g -> g.getDirection() == GiftDirection.GIVEN
						&& (g.getStatus() == GiftStatus.IDEA
								|| g.getStatus() == GiftStatus.PLANNED
								|| g.getStatus() == GiftStatus.ORDERED))
				.count();
		long readyCount = filtered.stream()
				.filter(g -> g.getDirection() == GiftDirection.GIVEN
						&& (g.getStatus() == GiftStatus.BOUGHT || g.getStatus() == GiftStatus.WRAPPED))
				.count();
		long givenCount = filtered.stream()
				.filter(g -> g.getDirection() == GiftDirection.GIVEN && g.getStatus() == GiftStatus.GIVEN)
				.count();
		long receivedCount = filtered.stream()
				.filter(g -> g.getDirection() == GiftDirection.RECEIVED)
				.count();

		BigDecimal totalSpend = filtered.stream()
				.filter(g -> g.getDirection() == GiftDirection.GIVEN && g.getStatus() != GiftStatus.CANCELLED)
				.map(Gift::getPrice)
				.filter(p -> p != null)
				.reduce(BigDecimal.ZERO, BigDecimal::add);

		BigDecimal totalBudget = filtered.stream()
				.filter(g -> g.getDirection() == GiftDirection.GIVEN && g.getStatus() != GiftStatus.CANCELLED)
				.map(Gift::getBudget)
				.filter(b -> b != null)
				.reduce(BigDecimal.ZERO, BigDecimal::add);

		List<Human> humans = humanRepo.findAllOrderByLastnameAscFirstnameAsc();

		List<HumanEvent> events = humanEventRepo.findAllByOrderByDaysUntilNextAsc();

		int currentYear = LocalDate.now(TimeZoneConfig.getZoneId()).getYear();
		List<Integer> distinctYears = new ArrayList<>(giftRepo.findDistinctOccasionYears());
		if (!distinctYears.contains(currentYear)) {
			distinctYears.add(currentYear);
			distinctYears.sort(Comparator.reverseOrder());
		}

		model.addAttribute("gifts", filtered);
		model.addAttribute("humans", humans);
		model.addAttribute("events", events);
		model.addAttribute("vendors", vendorRepo.findAll(Sort.by(Sort.Direction.ASC, "name")));
		model.addAttribute("directions", GiftDirection.values());
		model.addAttribute("occasions", GiftOccasion.values());
		model.addAttribute("statuses", GiftStatus.values());
		model.addAttribute("distinctYears", distinctYears);
		model.addAttribute("currentYear", currentYear);

		model.addAttribute("selectedDirection", dirFilter != null ? dirFilter.name() : "ALL");
		model.addAttribute("selectedOccasion", occFilter != null ? occFilter.name() : "ALL");
		model.addAttribute("selectedYear", year);
		model.addAttribute("selectedStatus", statusFilter != null ? statusFilter.name() : "ALL");
		model.addAttribute("selectedHumanId", humanId);

		model.addAttribute("openCount", openCount);
		model.addAttribute("readyCount", readyCount);
		model.addAttribute("givenCount", givenCount);
		model.addAttribute("receivedCount", receivedCount);
		model.addAttribute("totalSpend", totalSpend);
		model.addAttribute("totalBudget", totalBudget);

		// Accounting integration context
		Map<String, GiftAccountMapping> giftMappings = new LinkedHashMap<>();
		for (var entry : giftAccountingService.getMappingsMap().entrySet()) {
			giftMappings.put(entry.getKey().name(), entry.getValue());
		}
		model.addAttribute("giftMappings", giftMappings);
		model.addAttribute("accountingGiftAccounts", giftAccountingService.listPostableGiftAccountsInActiveBook());
		model.addAttribute("accountingPaymentAccounts", giftAccountingService.listPostablePaymentAccountsInActiveBook());
		model.addAttribute("unlinkedGiftSplits", giftAccountingService.findUnlinkedAccountingSplits(null));

		return "gifts";
	}

	@PostMapping("/gifts")
	public String saveGift(
			@RequestParam(required = false) @Nullable UUID id,
			@RequestParam String title,
			@RequestParam(required = false) @Nullable String description,
			@RequestParam(required = false, defaultValue = "GIVEN") GiftDirection direction,
			@RequestParam(required = false) @Nullable Long humanId,
			@RequestParam(required = false) @Nullable Long humanEventId,
			@RequestParam(required = false, defaultValue = "OTHER") GiftOccasion occasion,
			@RequestParam(required = false) @Nullable Integer occasionYear,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate occasionDate,
			@RequestParam(required = false) @Nullable GiftStatus status,
			@RequestParam(required = false) @Nullable BigDecimal price,
			@RequestParam(required = false) @Nullable BigDecimal budget,
			@RequestParam(required = false) @Nullable Long vendorId,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate purchaseDate,
			@RequestParam(required = false) @Nullable String url,
			@RequestParam(required = false) @Nullable String notes,
			@RequestParam(defaultValue = "false") boolean bookInAccounting,
			@RequestParam(required = false) @Nullable UUID paymentAccountId,
			RedirectAttributes redirectAttributes) {

		String trimmedTitle = title != null ? title.trim() : "";
		if (trimmedTitle.isEmpty()) {
			redirectAttributes.addFlashAttribute("errorMessage", "Gift title is required.");
			return "redirect:/gifts";
		}

		@Nullable Human human = (humanId != null && humanId > 0) ? humanRepo.findById(humanId).orElse(null) : null;
		if (human == null) {
			redirectAttributes.addFlashAttribute("errorMessage", "Contact (recipient or giver) is required.");
			return "redirect:/gifts";
		}

		Gift gift = (id != null) ? giftRepo.findById(id).orElseGet(Gift::new) : new Gift();
		gift.setTitle(trimmedTitle);
		gift.setDescription(trimToNull(description));
		gift.setDirection(direction != null ? direction : GiftDirection.GIVEN);
		gift.setHuman(human);

		if (humanEventId != null && humanEventId > 0) {
			gift.setHumanEvent(humanEventRepo.findById(humanEventId).orElse(null));
		} else {
			gift.setHumanEvent(null);
		}

		gift.setOccasion(occasion != null ? occasion : GiftOccasion.OTHER);
		if (occasionYear != null) {
			gift.setOccasionYear(occasionYear);
		} else if (occasionDate != null) {
			gift.setOccasionYear(occasionDate.getYear());
		} else {
			gift.setOccasionYear(LocalDate.now(TimeZoneConfig.getZoneId()).getYear());
		}
		gift.setOccasionDate(occasionDate);

		if (status != null) {
			gift.setStatus(status);
		} else if (gift.getDirection() == GiftDirection.RECEIVED) {
			gift.setStatus(GiftStatus.RECEIVED);
		} else {
			gift.setStatus(GiftStatus.IDEA);
		}

		gift.setPrice(price);
		gift.setBudget(budget);

		if (vendorId != null && vendorId > 0) {
			gift.setVendor(vendorRepo.findById(vendorId).orElse(null));
		} else {
			gift.setVendor(null);
		}

		gift.setPurchaseDate(purchaseDate);
		gift.setUrl(trimToNull(url));
		gift.setNotes(trimToNull(notes));

		Gift saved = giftRepo.save(gift);
		if (bookInAccounting && saved.getAccountingTransaction() == null) {
			try {
				giftAccountingService.bookGiftInAccounting(saved, paymentAccountId, null);
				redirectAttributes.addFlashAttribute("successMessage",
						"Gift saved and booked in Accounting.");
			} catch (IllegalArgumentException | IllegalStateException ex) {
				redirectAttributes.addFlashAttribute("errorMessage",
						"Gift saved, but Accounting booking failed: " + ex.getMessage());
			}
		} else {
			redirectAttributes.addFlashAttribute("successMessage", "Gift saved successfully.");
		}
		return "redirect:/gifts";
	}

	@PostMapping("/gifts/{id}/book")
	public String bookExistingGift(
			@PathVariable UUID id,
			@RequestParam(required = false) @Nullable UUID paymentAccountId,
			RedirectAttributes redirectAttributes) {
		Gift gift = giftRepo.findById(id).orElse(null);
		if (gift == null) {
			redirectAttributes.addFlashAttribute("errorMessage", "Gift not found.");
			return "redirect:/gifts";
		}
		try {
			giftAccountingService.bookGiftInAccounting(gift, paymentAccountId, null);
			redirectAttributes.addFlashAttribute("successMessage",
					"Booked \"" + gift.getTitle() + "\" in Accounting.");
		} catch (IllegalArgumentException | IllegalStateException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/gifts";
	}

	@PostMapping("/gifts/mappings")
	public String saveGiftMappings(
			@RequestParam Map<String, String> params,
			RedirectAttributes redirectAttributes) {
		for (GiftDirection dir : GiftDirection.values()) {
			String accName = params.get("acc_" + dir.name());
			String payName = params.get("pay_" + dir.name());
			giftAccountingService.saveMapping(dir, accName, payName);
		}
		redirectAttributes.addFlashAttribute("successMessage", "Gift accounting mappings saved.");
		return "redirect:/gifts";
	}

	@PostMapping("/gifts/import-from-accounting")
	public String importGiftFromAccounting(
			@RequestParam UUID splitId,
			@RequestParam Long humanId,
			@RequestParam GiftDirection direction,
			@RequestParam(defaultValue = "OTHER") GiftOccasion occasion,
			RedirectAttributes redirectAttributes) {
		try {
			Gift imported = giftAccountingService.importAccountingSplitAsGift(splitId, humanId, direction, occasion);
			redirectAttributes.addFlashAttribute("successMessage",
					"Imported \"" + imported.getTitle() + "\" from Accounting into Gifts.");
		} catch (IllegalArgumentException | IllegalStateException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/gifts";
	}

	@PostMapping("/gifts/{id}/status")
	public String updateGiftStatus(
			@PathVariable UUID id,
			@RequestParam GiftStatus status,
			RedirectAttributes redirectAttributes) {
		giftRepo.findById(id).ifPresent(gift -> {
			gift.setStatus(status);
			if (status == GiftStatus.BOUGHT && gift.getPurchaseDate() == null) {
				gift.setPurchaseDate(LocalDate.now(TimeZoneConfig.getZoneId()));
			}
			giftRepo.save(gift);
			redirectAttributes.addFlashAttribute("successMessage",
					"Updated \"" + gift.getTitle() + "\" to " + status.getDisplayName() + ".");
		});
		return "redirect:/gifts";
	}

	@PostMapping("/gifts/{id}/delete")
	public String deleteGift(@PathVariable UUID id, RedirectAttributes redirectAttributes) {
		if (giftRepo.existsById(id)) {
			giftRepo.deleteById(id);
			redirectAttributes.addFlashAttribute("successMessage", "Gift deleted.");
		}
		return "redirect:/gifts";
	}

	private static <E extends Enum<E>> @Nullable E parseEnum(Class<E> enumType, @Nullable String value) {
		if (value == null || value.isBlank() || "ALL".equalsIgnoreCase(value.trim())) {
			return null;
		}
		try {
			return Enum.valueOf(enumType, value.trim().toUpperCase(java.util.Locale.ROOT));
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
