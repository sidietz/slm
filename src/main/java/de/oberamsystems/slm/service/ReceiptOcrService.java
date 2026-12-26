package de.oberamsystems.slm.service;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingSplitRepository;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.DocumentCategory;
import de.oberamsystems.slm.model.Job;
import de.oberamsystems.slm.model.ReceiptDraftStatus;
import de.oberamsystems.slm.model.ReceiptOcrDraft;
import de.oberamsystems.slm.model.ReceiptOcrDraftRepository;
import de.oberamsystems.slm.model.ReceiptOcrJob;
import de.oberamsystems.slm.model.VaultDocument;
import de.oberamsystems.slm.service.AccountingService.SplitInput;
import de.oberamsystems.slm.service.job.JobExecutionService;

@Service
public class ReceiptOcrService {

	public record ReceiptUploadResult(ReceiptOcrDraft draft, ReceiptOcrJob job, int queuePosition) {
	}

	private final VaultDocumentStorageService vaultStorage;
	private final JobExecutionService jobExecutionService;
	private final ReceiptOcrDraftRepository draftRepo;
	private final AccountingService accountingService;
	private final AccountingSplitRepository splitRepo;
	private final AccountingAttachmentStorageService attachmentStorage;
	private final TaxItemService taxItemService;

	public ReceiptOcrService(
			VaultDocumentStorageService vaultStorage,
			JobExecutionService jobExecutionService,
			ReceiptOcrDraftRepository draftRepo,
			AccountingService accountingService,
			AccountingSplitRepository splitRepo,
			AccountingAttachmentStorageService attachmentStorage,
			TaxItemService taxItemService) {
		this.vaultStorage = vaultStorage;
		this.jobExecutionService = jobExecutionService;
		this.draftRepo = draftRepo;
		this.accountingService = accountingService;
		this.splitRepo = splitRepo;
		this.attachmentStorage = attachmentStorage;
		this.taxItemService = taxItemService;
	}

	@Transactional
	public ReceiptUploadResult uploadReceipt(MultipartFile file, boolean useAi) throws IOException {
		VaultDocument vaultDoc = vaultStorage.store(
				file, null, DocumentCategory.RECEIPT_INVOICE,
				LocalDate.now(TimeZoneConfig.getZoneId()), null, 30,
				null, "receipt,accounting", null, null, null, null, null, null, null);

		ReceiptOcrDraft draft = new ReceiptOcrDraft();
		draft.setVaultDocument(vaultDoc);
		draft.setStatus(ReceiptDraftStatus.QUEUED);
		ReceiptOcrDraft savedDraft = draftRepo.saveAndFlush(draft);

		ReceiptOcrJob job = new ReceiptOcrJob();
		job.setVaultDocument(vaultDoc);
		job.setReceiptDraft(savedDraft);
		job.setUseAi(useAi);
		job.setQueueName(Job.QUEUE_LLM);
		job.setTitle("Receipt OCR: " + vaultDoc.getOriginalFilename());
		JobExecutionService.EnqueuedJob<ReceiptOcrJob> enqueued = jobExecutionService.enqueue(job);
		return new ReceiptUploadResult(savedDraft, enqueued.job(), enqueued.queuePosition());
	}

	public List<ReceiptOcrDraft> listDrafts(@Nullable ReceiptDraftStatus status) {
		return status != null
				? draftRepo.findByStatusOrderByCreatedAtDesc(status)
				: draftRepo.findAllByOrderByCreatedAtDesc();
	}

	public ReceiptOcrDraft getDraft(UUID draftId) {
		return draftRepo.findWithDetailsById(draftId)
				.orElseThrow(() -> new IllegalArgumentException("Receipt OCR draft not found: " + draftId));
	}

	@Transactional
	public AccountingTransaction bookDraftToAccounting(
			UUID draftId,
			LocalDate entryDate,
			String description,
			UUID expenseAccountId,
			UUID paymentAccountId,
			BigDecimal amount,
			@Nullable String memo,
			boolean taxRelevant) throws IOException {
		ReceiptOcrDraft draft = getDraft(draftId);
		if (draft.getStatus() == ReceiptDraftStatus.BOOKED && draft.getBookedTransaction() != null) {
			throw new IllegalStateException("Receipt draft has already been booked.");
		}
		BigDecimal positiveAmount = amount.abs().setScale(2, RoundingMode.HALF_UP);
		if (positiveAmount.compareTo(BigDecimal.ZERO) <= 0) {
			throw new IllegalArgumentException("Booking amount must be positive.");
		}

		// Debit expense (+amount), Credit bank/payment account (-amount)
		AccountingTransaction tx = accountingService.recordTransaction(
				entryDate,
				description,
				null,
				memo,
				List.of(
						new SplitInput(expenseAccountId, positiveAmount, memo),
						new SplitInput(paymentAccountId, positiveAmount.negate(), memo)));

		// Flag expense split as tax-relevant if requested
		if (taxRelevant) {
			for (AccountingSplit split : tx.getSplits()) {
				if (expenseAccountId.equals(split.getAccount().getId()) && !split.isTaxRelevant()) {
					split.setTaxRelevant(true);
					splitRepo.save(split);
					taxItemService.syncFromSplit(split);
				}
			}
		}

		// Attach original receipt file directly to the AccountingTransaction
		VaultDocument doc = draft.getVaultDocument();
		if (doc != null && tx.getId() != null) {
			byte[] bytes = vaultStorage.loadBytes(doc);
			attachmentStorage.storeBytes(tx.getId(), bytes, doc.getOriginalFilename(), doc.getContentType());
		}

		draft.setMerchantName(description.trim());
		draft.setReceiptDate(entryDate);
		draft.setTotalAmount(positiveAmount);
		draft.setTaxRelevant(taxRelevant);
		draft.setBookedTransaction(tx);
		draft.setStatus(ReceiptDraftStatus.BOOKED);
		draftRepo.save(draft);

		return Objects.requireNonNull(tx);
	}

	@Transactional
	public void discardDraft(UUID draftId) {
		ReceiptOcrDraft draft = getDraft(draftId);
		draft.setStatus(ReceiptDraftStatus.DISCARDED);
		draftRepo.save(draft);
	}
}
