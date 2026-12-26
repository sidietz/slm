package de.oberamsystems.slm.mcp;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.model.DocumentCategory;
import de.oberamsystems.slm.model.ReceiptDraftStatus;
import de.oberamsystems.slm.model.ReceiptOcrDraft;
import de.oberamsystems.slm.model.VaultDocument;
import de.oberamsystems.slm.service.ReceiptOcrService;
import de.oberamsystems.slm.service.VaultDocumentStorageService;
import de.oberamsystems.slm.service.job.JobExecutionService;
import de.oberamsystems.slm.service.job.JobExecutionService.BackgroundJobView;
import de.oberamsystems.slm.service.job.JobExecutionService.BackgroundQueueSnapshot;

@Service
public class McpDocumentTools {

	private final VaultDocumentStorageService vaultStorage;
	private final JobExecutionService jobExecutionService;
	private final ReceiptOcrService receiptOcrService;

	public McpDocumentTools(
			VaultDocumentStorageService vaultStorage,
			JobExecutionService jobExecutionService,
			ReceiptOcrService receiptOcrService) {
		this.vaultStorage = vaultStorage;
		this.jobExecutionService = jobExecutionService;
		this.receiptOcrService = receiptOcrService;
	}

	@Tool(description = "List documents stored in the Personal Document Vault (/documents), optionally filtered by category or expiring-only status.")
	public List<Map<String, Object>> listVaultDocuments(
			@ToolParam(description = "Optional DocumentCategory (WARRANTY, INSURANCE, UNIVERSITY_CERTIFICATE, VEHICLE_PAPER, MEDICAL_LAB, ID_PASSPORT, CONTRACT_DOC, RECEIPT_INVOICE, TAX_RECORD, OTHER)", required = false) @Nullable String category,
			@ToolParam(description = "If true, only return expired or expiring-soon documents", required = false) @Nullable Boolean expiringOnly) {
		DocumentCategory cat = parseCategory(category);
		String expiryFilter = Boolean.TRUE.equals(expiringOnly) ? "EXPIRING" : null;
		return vaultStorage.listDocuments(cat, null, expiryFilter).stream()
				.map(McpDocumentTools::toDocMap)
				.toList();
	}

	@Tool(description = "Search Personal Document Vault documents across title, issuer, tags, filename, and extracted OCR text.")
	public List<Map<String, Object>> searchVaultDocuments(
			@ToolParam(description = "Search keyword (e.g. TÜV, Allianz, Ferritin, Rewe)") String query) {
		return vaultStorage.listDocuments(null, query, null).stream()
				.map(McpDocumentTools::toDocMap)
				.toList();
	}

	@Tool(description = "Retrieve vault documents that are already expired or expiring soon (default uses each document's reminder window, or override with daysAhead).")
	public List<Map<String, Object>> getExpiringDocuments(
			@ToolParam(description = "Optional days-ahead override (e.g. 60)", required = false) @Nullable Integer daysAhead) {
		return vaultStorage.findExpiringDocuments(daysAhead).stream()
				.map(McpDocumentTools::toDocMap)
				.toList();
	}

	@Tool(description = "List active and recent polymorphic background jobs (Learning Plans, Lab PDF-OCR, Receipt OCR, Vault Auto-Tagging) with FIFO queue positions.")
	public Map<String, Object> listBackgroundJobs(
			@ToolParam(description = "Optional jobType filter (LEARNING_PLAN, LAB_REPORT_OCR, RECEIPT_OCR, VAULT_TAGGING)", required = false) @Nullable String jobType,
			@ToolParam(description = "Optional queueName filter (LLM, DEFAULT)", required = false) @Nullable String queueName) {
		BackgroundQueueSnapshot snap = jobExecutionService.getQueueSnapshot(jobType, queueName);
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("activeCount", snap.activeCount());
		out.put("runningCount", snap.runningCount());
		out.put("queuedCount", snap.queuedCount());
		out.put("llmConcurrency", snap.llmConcurrency());
		out.put("jobs", snap.jobs().stream().map(McpDocumentTools::toJobMap).toList());
		return out;
	}

	@Tool(description = "Get live status, queue position, elapsed seconds, and result URL for a single background job UUID.")
	public Map<String, Object> getBackgroundJobStatus(
			@ToolParam(description = "Background job UUID") String jobId) {
		return toJobMap(jobExecutionService.getJobView(UUID.fromString(jobId.trim())));
	}

	@Tool(description = "Cancel a queued background job before it starts running.")
	public Map<String, Object> cancelBackgroundJob(
			@ToolParam(description = "Queued background job UUID") String jobId) {
		var cancelled = jobExecutionService.cancelJob(UUID.fromString(jobId.trim()));
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("id", cancelled.getId() != null ? cancelled.getId().toString() : null);
		out.put("jobType", cancelled.getJobType());
		out.put("status", cancelled.getStatus().name());
		out.put("message", cancelled.getMessage());
		return out;
	}

	@Tool(description = "List OCR-extracted receipt drafts (/accounting/receipts), optionally filtered by status (QUEUED, RUNNING, NEEDS_REVIEW, BOOKED, DISCARDED, FAILED).")
	public List<Map<String, Object>> listReceiptOcrDrafts(
			@ToolParam(description = "Optional ReceiptDraftStatus filter", required = false) @Nullable String status) {
		ReceiptDraftStatus parsed = null;
		if (status != null && !status.isBlank()) {
			parsed = ReceiptDraftStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
		}
		return receiptOcrService.listDrafts(parsed).stream()
				.map(McpDocumentTools::toReceiptDraftMap)
				.toList();
	}

	private static @Nullable DocumentCategory parseCategory(@Nullable String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		return DocumentCategory.valueOf(raw.trim().toUpperCase(Locale.ROOT));
	}

	private static Map<String, Object> toDocMap(VaultDocument d) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", d.getId() != null ? d.getId().toString() : null);
		m.put("title", d.getTitle());
		m.put("category", d.getCategory().name());
		m.put("documentDate", d.getDocumentDate() != null ? d.getDocumentDate().toString() : null);
		m.put("expiryDate", d.getExpiryDate() != null ? d.getExpiryDate().toString() : null);
		m.put("daysUntilExpiry", d.getDaysUntilExpiry());
		m.put("expired", d.isExpired());
		m.put("issuer", d.getIssuer());
		m.put("tags", d.getTags());
		m.put("originalFilename", d.getOriginalFilename());
		return m;
	}

	private static Map<String, Object> toJobMap(BackgroundJobView j) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", j.id().toString());
		m.put("jobType", j.jobType());
		m.put("queueName", j.queueName());
		m.put("title", j.title());
		m.put("status", j.status().name());
		m.put("queuePosition", j.queuePosition());
		m.put("progressPercent", j.progressPercent());
		m.put("elapsedSeconds", j.elapsedSeconds());
		m.put("message", j.message());
		m.put("resultUrl", j.resultUrl());
		return m;
	}

	private static Map<String, Object> toReceiptDraftMap(ReceiptOcrDraft d) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", d.getId() != null ? d.getId().toString() : null);
		m.put("status", d.getStatus().name());
		m.put("merchantName", d.getMerchantName());
		m.put("receiptDate", d.getReceiptDate() != null ? d.getReceiptDate().toString() : null);
		m.put("totalAmount", d.getTotalAmount());
		m.put("currency", d.getCurrency());
		m.put("vatAmount", d.getVatAmount());
		m.put("suggestedExpenseAccount", d.getSuggestedExpenseAccount());
		m.put("matchedRuleName", d.getMatchedRuleName());
		m.put("targetDomain", d.getTargetDomain());
		m.put("taxRelevant", d.isTaxRelevant());
		m.put("bookedTransactionId", d.getBookedTransaction() != null && d.getBookedTransaction().getId() != null
				? d.getBookedTransaction().getId().toString() : null);
		return m;
	}
}
