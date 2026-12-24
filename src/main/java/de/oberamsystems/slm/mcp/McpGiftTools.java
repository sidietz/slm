package de.oberamsystems.slm.mcp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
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
import de.oberamsystems.slm.model.Gift;
import de.oberamsystems.slm.model.GiftAccountMapping;
import de.oberamsystems.slm.model.GiftDirection;
import de.oberamsystems.slm.model.GiftOccasion;
import de.oberamsystems.slm.model.GiftRepository;
import de.oberamsystems.slm.model.GiftStatus;
import de.oberamsystems.slm.model.Human;
import de.oberamsystems.slm.model.HumanRepository;
import de.oberamsystems.slm.service.GiftAccountingService;

@Service
public class McpGiftTools {

	private final GiftRepository giftRepo;
	private final HumanRepository humanRepo;
	private final GiftAccountingService giftAccountingService;

	public McpGiftTools(
			GiftRepository giftRepo,
			HumanRepository humanRepo,
			GiftAccountingService giftAccountingService) {
		this.giftRepo = giftRepo;
		this.humanRepo = humanRepo;
		this.giftAccountingService = giftAccountingService;
	}

	@Tool(description = "List and filter gifts (given or received) by contact name, occasion (e.g. CHRISTMAS, BIRTHDAY, ANNIVERSARY), year, status (IDEA, PLANNED, ORDERED, BOUGHT, WRAPPED, GIVEN, RECEIVED, CANCELLED), or direction (GIVEN, RECEIVED).")
	public List<Map<String, Object>> getGifts(
			@ToolParam(description = "Optional case-insensitive substring of the contact's name", required = false) @Nullable String humanName,
			@ToolParam(description = "Optional occasion enum (CHRISTMAS, BIRTHDAY, ANNIVERSARY, WEDDING, etc.)", required = false) @Nullable String occasion,
			@ToolParam(description = "Optional occasion year (e.g. 2026)", required = false) @Nullable Integer year,
			@ToolParam(description = "Optional status enum (IDEA, PLANNED, ORDERED, BOUGHT, WRAPPED, GIVEN, RECEIVED, CANCELLED)", required = false) @Nullable String status,
			@ToolParam(description = "Optional direction enum (GIVEN or RECEIVED)", required = false) @Nullable String direction) {

		@Nullable GiftOccasion occFilter = parseEnum(GiftOccasion.class, occasion);
		@Nullable GiftStatus statusFilter = parseEnum(GiftStatus.class, status);
		@Nullable GiftDirection dirFilter = parseEnum(GiftDirection.class, direction);
		@Nullable String nameFilter = (humanName != null && !humanName.isBlank()) ? humanName.trim().toLowerCase(Locale.ROOT) : null;

		return giftRepo.findAllOrdered().stream()
				.filter(g -> dirFilter == null || g.getDirection() == dirFilter)
				.filter(g -> occFilter == null || g.getOccasion() == occFilter)
				.filter(g -> year == null || (g.getOccasionYear() != null && g.getOccasionYear().equals(year)))
				.filter(g -> statusFilter == null || g.getStatus() == statusFilter)
				.filter(g -> nameFilter == null || (g.getHuman() != null
						&& g.getHuman().getFullName().toLowerCase(Locale.ROOT).contains(nameFilter)))
				.map(this::toDto)
				.toList();
	}

	@Tool(description = "Create a new gift idea or logged gift for a contact (humanId) in Simon's Life Manager.")
	public Map<String, Object> createGift(
			@ToolParam(description = "Contact ID (Human.id) of the recipient or giver") Long humanId,
			@ToolParam(description = "Title of the gift") String title,
			@ToolParam(description = "Occasion (CHRISTMAS, BIRTHDAY, ANNIVERSARY, WEDDING, OTHER, etc.)", required = false) @Nullable String occasion,
			@ToolParam(description = "Target year (defaults to current year)", required = false) @Nullable Integer occasionYear,
			@ToolParam(description = "Direction: GIVEN (default) or RECEIVED", required = false) @Nullable String direction,
			@ToolParam(description = "Status: IDEA (default), PLANNED, ORDERED, BOUGHT, WRAPPED, GIVEN, RECEIVED", required = false) @Nullable String status,
			@ToolParam(description = "Optional price in EUR", required = false) @Nullable BigDecimal price,
			@ToolParam(description = "Optional budget cap in EUR", required = false) @Nullable BigDecimal budget,
			@ToolParam(description = "Optional product URL", required = false) @Nullable String url,
			@ToolParam(description = "Optional notes", required = false) @Nullable String notes) {

		Human human = humanRepo.findById(humanId)
				.orElseThrow(() -> new IllegalArgumentException("Contact not found: " + humanId));

		GiftDirection dir = parseEnum(GiftDirection.class, direction);
		GiftOccasion occ = parseEnum(GiftOccasion.class, occasion);
		GiftStatus st = parseEnum(GiftStatus.class, status);

		Gift gift = new Gift();
		gift.setTitle(title.trim());
		gift.setHuman(human);
		gift.setDirection(dir != null ? dir : GiftDirection.GIVEN);
		gift.setOccasion(occ != null ? occ : GiftOccasion.OTHER);
		gift.setOccasionYear(occasionYear != null ? occasionYear : LocalDate.now(TimeZoneConfig.getZoneId()).getYear());
		gift.setStatus(st != null ? st : (gift.getDirection() == GiftDirection.RECEIVED ? GiftStatus.RECEIVED : GiftStatus.IDEA));
		gift.setPrice(price);
		gift.setBudget(budget);
		gift.setUrl(url);
		gift.setNotes(notes);

		Gift saved = giftRepo.save(gift);
		return toDto(saved);
	}

	@Tool(description = "Update the status of an existing gift by its UUID (IDEA, PLANNED, ORDERED, BOUGHT, WRAPPED, GIVEN, RECEIVED, CANCELLED).")
	public Map<String, Object> updateGiftStatus(
			@ToolParam(description = "UUID of the gift") String giftId,
			@ToolParam(description = "New status enum") String status) {

		UUID uuid = UUID.fromString(giftId.trim());
		Gift gift = giftRepo.findById(uuid)
				.orElseThrow(() -> new IllegalArgumentException("Gift not found: " + giftId));
		GiftStatus newStatus = GiftStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
		gift.setStatus(newStatus);
		if (newStatus == GiftStatus.BOUGHT && gift.getPurchaseDate() == null) {
			gift.setPurchaseDate(LocalDate.now(TimeZoneConfig.getZoneId()));
		}
		return toDto(giftRepo.save(gift));
	}

	private Map<String, Object> toDto(Gift g) {
		Map<String, Object> dto = new LinkedHashMap<>();
		dto.put("id", g.getId() != null ? g.getId().toString() : "");
		dto.put("title", g.getTitle());
		dto.put("direction", g.getDirection().name());
		dto.put("contact", g.getHuman() != null ? g.getHuman().getFullName() : "");
		dto.put("occasion", g.getOccasion().name());
		if (g.getOccasionYear() != null) {
			dto.put("occasionYear", g.getOccasionYear());
		}
		if (g.getOccasionDate() != null) {
			dto.put("occasionDate", g.getOccasionDate().toString());
		}
		dto.put("status", g.getStatus().name());
		if (g.getPrice() != null) {
			dto.put("price", g.getPrice());
		}
		if (g.getBudget() != null) {
			dto.put("budget", g.getBudget());
		}
		if (g.getUrl() != null) {
			dto.put("url", g.getUrl());
		}
		if (g.getNotes() != null) {
			dto.put("notes", g.getNotes());
		}
		if (g.getAccountingTransaction() != null && g.getAccountingTransaction().getId() != null) {
			dto.put("accountingTransactionId", g.getAccountingTransaction().getId().toString());
		}
		return dto;
	}

	@Tool(description = "Book an existing gift (with price > 0) in /accounting using its direction's mapped account (default Aufwendungen:Geschenke for GIVEN, Erträge:Geschenke for RECEIVED)")
	public Map<String, Object> bookGiftInAccounting(
			@ToolParam(description = "UUID of the gift to book") String giftId,
			@ToolParam(description = "Optional payment/counter account fullName (defaults to mapping default or Girokonto)", required = false) @Nullable String paymentAccountFullName) {

		UUID uuid = UUID.fromString(giftId.trim());
		Gift gift = giftRepo.findById(uuid)
				.orElseThrow(() -> new IllegalArgumentException("Gift not found: " + giftId));
		var tx = giftAccountingService.bookGiftInAccounting(gift, null, paymentAccountFullName);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("giftId", uuid.toString());
		res.put("accountingTransactionId", String.valueOf(tx.getId()));
		res.put("entryDate", tx.getEntryDate().toString());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "List all configured mappings from GiftDirection (GIVEN, RECEIVED) to Accounting account full names")
	public List<Map<String, Object>> listGiftAccountMappings() {
		Map<GiftDirection, GiftAccountMapping> mappings = giftAccountingService.getMappingsMap();
		List<Map<String, Object>> list = new ArrayList<>();
		for (GiftDirection dir : GiftDirection.values()) {
			GiftAccountMapping m = mappings.get(dir);
			if (m != null) {
				Map<String, Object> entry = new LinkedHashMap<>();
				entry.put("direction", dir.name());
				entry.put("accountFullName", m.getAccountFullName());
				entry.put("defaultPaymentAccountFullName", m.getDefaultPaymentAccountFullName());
				list.add(entry);
			}
		}
		return list;
	}

	@Tool(description = "Configure or clear the Accounting account mapping for a GiftDirection (GIVEN or RECEIVED)")
	public Map<String, Object> setGiftAccountMapping(
			@ToolParam(description = "GiftDirection enum name: GIVEN or RECEIVED") String direction,
			@ToolParam(description = "Target Accounting account fullName (e.g. 'Aufwendungen:Geschenke', blank to remove)", required = false) @Nullable String accountFullName,
			@ToolParam(description = "Optional default payment account fullName (e.g. 'Aktiva:Barvermögen:Girokonto')", required = false) @Nullable String defaultPaymentAccountFullName) {

		GiftDirection dir = GiftDirection.valueOf(direction.trim().toUpperCase(Locale.ROOT));
		GiftAccountMapping saved = giftAccountingService.saveMapping(dir, accountFullName, defaultPaymentAccountFullName);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("direction", dir.name());
		res.put("accountFullName", saved != null ? saved.getAccountFullName() : null);
		res.put("defaultPaymentAccountFullName", saved != null ? saved.getDefaultPaymentAccountFullName() : null);
		res.put("status", "SUCCESS");
		return res;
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
