package de.oberamsystems.slm.controller;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountingAttachment;
import de.oberamsystems.slm.model.AccountingAttachmentRepository;
import de.oberamsystems.slm.model.TaxDocument;
import de.oberamsystems.slm.model.TaxDocumentType;
import de.oberamsystems.slm.model.TaxItem;
import de.oberamsystems.slm.model.TaxItemDirection;
import de.oberamsystems.slm.service.TaxDocumentStorageService;
import de.oberamsystems.slm.service.TaxItemService;
import de.oberamsystems.slm.util.TaxCategoryCatalog;

@Controller
@RequestMapping("/tax-items")
public class TaxItemController {

	private final TaxItemService taxItemService;
	private final TaxDocumentStorageService documentStorage;
	private final AccountingAttachmentRepository accountingAttachmentRepo;

	public TaxItemController(
			TaxItemService taxItemService,
			TaxDocumentStorageService documentStorage,
			AccountingAttachmentRepository accountingAttachmentRepo) {
		this.taxItemService = taxItemService;
		this.documentStorage = documentStorage;
		this.accountingAttachmentRepo = accountingAttachmentRepo;
	}

	@GetMapping
	public String listTaxItems(
			@RequestParam(name = "year", required = false) @Nullable Integer yearParam,
			@RequestParam(name = "direction", required = false) @Nullable String dirParam,
			@RequestParam(name = "uncategorizedOnly", required = false, defaultValue = "false") boolean uncategorizedOnly,
			Model model) {

		List<Integer> years = taxItemService.listAvailableYears();
		int activeYear = yearParam != null ? yearParam : LocalDate.now(TimeZoneConfig.getZoneId()).getYear();
		if (!years.contains(activeYear)) {
			years = new java.util.ArrayList<>(years);
			years.add(activeYear);
			years.sort(java.util.Comparator.reverseOrder());
		}

		@Nullable TaxItemDirection filterDir = null;
		if ("INCOME".equalsIgnoreCase(dirParam)) {
			filterDir = TaxItemDirection.INCOME;
		} else if ("EXPENSE".equalsIgnoreCase(dirParam)) {
			filterDir = TaxItemDirection.EXPENSE;
		}

		List<TaxItem> allYearItems = taxItemService.listItems(activeYear, null);
		List<TaxItem> visibleItems = taxItemService.listItems(activeYear, filterDir, uncategorizedOnly);

		BigDecimal totalIncome = BigDecimal.ZERO;
		BigDecimal totalExpenses = BigDecimal.ZERO;
		int uncategorizedCount = 0;
		for (TaxItem item : allYearItems) {
			if (item.getDirection() == TaxItemDirection.INCOME) {
				totalIncome = totalIncome.add(item.getEffectiveAmount());
			} else {
				totalExpenses = totalExpenses.add(item.getEffectiveAmount());
			}
			if (item.isUncategorized()) {
				uncategorizedCount++;
			}
		}

		List<UUID> itemIds = visibleItems.stream().map(TaxItem::getId).filter(java.util.Objects::nonNull).toList();
		Map<UUID, TaxDocument> docsByItem = taxItemService.findDocumentsByTaxItemIds(itemIds);

		// Collect available AccountingAttachments for items linked to an AccountingSplit
		Map<UUID, List<AccountingAttachment>> attachmentsByItem = new LinkedHashMap<>();
		for (TaxItem item : visibleItems) {
			if (item.getId() != null && item.getAccountingSplit() != null
					&& item.getAccountingSplit().getTransaction() != null
					&& item.getAccountingSplit().getTransaction().getId() != null) {
				List<AccountingAttachment> atts = accountingAttachmentRepo
						.findByTransactionIdOrderByUploadedAtDesc(item.getAccountingSplit().getTransaction().getId());
				if (!atts.isEmpty()) {
					attachmentsByItem.put(item.getId(), atts);
				}
			}
		}

		model.addAttribute("years", years);
		model.addAttribute("activeYear", activeYear);
		model.addAttribute("activeDirection", filterDir != null ? filterDir.name() : "ALL");
		model.addAttribute("uncategorizedOnly", uncategorizedOnly);
		model.addAttribute("items", visibleItems);
		model.addAttribute("docsByItem", docsByItem);
		model.addAttribute("attachmentsByItem", attachmentsByItem);
		model.addAttribute("totalIncome", totalIncome);
		model.addAttribute("totalExpenses", totalExpenses);
		model.addAttribute("uncategorizedCount", uncategorizedCount);
		model.addAttribute("receiptsCount", docsByItem.size());
		model.addAttribute("expenseGroups", TaxCategoryCatalog.groupsForDirection(TaxItemDirection.EXPENSE));
		model.addAttribute("incomeGroups", TaxCategoryCatalog.groupsForDirection(TaxItemDirection.INCOME));
		model.addAttribute("documentTypes", TaxDocumentType.values());
		model.addAttribute("today", LocalDate.now(TimeZoneConfig.getZoneId()));

		return "tax-items";
	}

	@PostMapping
	public String createManualItem(
			@RequestParam TaxItemDirection direction,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate entryDate,
			@RequestParam BigDecimal amount,
			@RequestParam(required = false) @Nullable BigDecimal deductiblePct,
			@RequestParam String subcategoryCode,
			@RequestParam String description,
			@RequestParam(required = false) @Nullable String notes,
			RedirectAttributes redirectAttributes) {
		try {
			TaxItem item = taxItemService.createManualItem(
					direction, entryDate, amount, deductiblePct, subcategoryCode, description, notes);
			redirectAttributes.addFlashAttribute("successMessage", "Added tax item '" + item.getDescription() + "'.");
			return "redirect:/tax-items?year=" + item.getTaxYear();
		} catch (IllegalArgumentException e) {
			redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
			return "redirect:/tax-items";
		}
	}

	@PostMapping("/{id}/categorize")
	public String categorizeItem(
			@PathVariable UUID id,
			@RequestParam String subcategoryCode,
			@RequestParam(required = false) @Nullable BigDecimal deductiblePct,
			@RequestParam(required = false) @Nullable String notes,
			@RequestParam(defaultValue = "2026") int year,
			@RequestParam(required = false) @Nullable String direction,
			@RequestParam(defaultValue = "false") boolean uncategorizedOnly,
			RedirectAttributes redirectAttributes) {
		try {
			taxItemService.categorizeItem(id, subcategoryCode, deductiblePct, notes);
			redirectAttributes.addFlashAttribute("successMessage", "Updated tax item category.");
		} catch (IllegalArgumentException e) {
			redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
		}
		return buildRedirectUrl(year, direction, uncategorizedOnly);
	}

	@PostMapping("/{id}/delete")
	public String deleteItem(
			@PathVariable UUID id,
			@RequestParam(defaultValue = "2026") int year,
			@RequestParam(required = false) @Nullable String direction,
			@RequestParam(defaultValue = "false") boolean uncategorizedOnly,
			RedirectAttributes redirectAttributes) {
		taxItemService.deleteManualOrUnlinkItem(id);
		redirectAttributes.addFlashAttribute("successMessage", "Removed tax item.");
		return buildRedirectUrl(year, direction, uncategorizedOnly);
	}

	@PostMapping("/{id}/document")
	public String uploadDocument(
			@PathVariable UUID id,
			@RequestParam TaxDocumentType documentType,
			@RequestParam("file") MultipartFile file,
			@RequestParam(defaultValue = "2026") int year,
			@RequestParam(required = false) @Nullable String direction,
			@RequestParam(defaultValue = "false") boolean uncategorizedOnly,
			RedirectAttributes redirectAttributes) {
		try {
			documentStorage.uploadPdf(id, documentType, file);
			redirectAttributes.addFlashAttribute("successMessage", "Uploaded PDF receipt.");
		} catch (IllegalArgumentException | IOException e) {
			redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
		}
		return buildRedirectUrl(year, direction, uncategorizedOnly);
	}

	@PostMapping("/{id}/link-attachment")
	public String linkAccountingAttachment(
			@PathVariable UUID id,
			@RequestParam TaxDocumentType documentType,
			@RequestParam UUID accountingAttachmentId,
			@RequestParam(defaultValue = "2026") int year,
			@RequestParam(required = false) @Nullable String direction,
			@RequestParam(defaultValue = "false") boolean uncategorizedOnly,
			RedirectAttributes redirectAttributes) {
		try {
			documentStorage.linkAccountingAttachment(id, documentType, accountingAttachmentId);
			redirectAttributes.addFlashAttribute("successMessage", "Linked accounting receipt PDF.");
		} catch (IllegalArgumentException e) {
			redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
		}
		return buildRedirectUrl(year, direction, uncategorizedOnly);
	}

	@GetMapping("/documents/{docId}/download")
	public ResponseEntity<byte[]> downloadDocument(@PathVariable UUID docId) throws IOException {
		TaxDocument doc = documentStorage.getDocument(docId);
		byte[] bytes = documentStorage.loadBytes(doc);
		String filename = doc.getOriginalFilename() != null ? doc.getOriginalFilename() : "tax-receipt.pdf";
		MediaType mediaType = MediaType.APPLICATION_PDF;
		if (doc.getContentType() != null && !doc.getContentType().isBlank()) {
			try {
				mediaType = MediaType.parseMediaType(doc.getContentType());
			} catch (Exception ignored) {
				mediaType = MediaType.APPLICATION_PDF;
			}
		}
		return ResponseEntity.ok()
				.contentType(mediaType)
				.header(HttpHeaders.CONTENT_DISPOSITION,
						ContentDisposition.inline().filename(filename).build().toString())
				.body(bytes);
	}

	@PostMapping("/documents/{docId}/delete")
	public String deleteDocument(
			@PathVariable UUID docId,
			@RequestParam(defaultValue = "2026") int year,
			@RequestParam(required = false) @Nullable String direction,
			@RequestParam(defaultValue = "false") boolean uncategorizedOnly,
			RedirectAttributes redirectAttributes) {
		documentStorage.deleteDocument(docId);
		redirectAttributes.addFlashAttribute("successMessage", "Deleted tax receipt.");
		return buildRedirectUrl(year, direction, uncategorizedOnly);
	}

	private String buildRedirectUrl(int year, @Nullable String direction, boolean uncategorizedOnly) {
		StringBuilder sb = new StringBuilder("redirect:/tax-items?year=").append(year);
		if (direction != null && !direction.isBlank() && !"ALL".equalsIgnoreCase(direction)) {
			sb.append("&direction=").append(direction.trim().toUpperCase(Locale.ROOT));
		}
		if (uncategorizedOnly) {
			sb.append("&uncategorizedOnly=true");
		}
		return sb.toString();
	}
}
