package de.oberamsystems.slm.service.job;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBankImportRule;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.ReceiptDraftStatus;
import de.oberamsystems.slm.model.ReceiptOcrDraft;
import de.oberamsystems.slm.model.ReceiptOcrDraftRepository;
import de.oberamsystems.slm.model.ReceiptOcrJob;
import de.oberamsystems.slm.model.ReceiptOcrJobRepository;
import de.oberamsystems.slm.model.VaultDocument;
import de.oberamsystems.slm.model.VaultDocumentRepository;
import de.oberamsystems.slm.service.AccountingBankImportRuleService;
import de.oberamsystems.slm.service.AccountingBankImportRuleService.RuleMatch;
import de.oberamsystems.slm.service.AccountingBookService;
import de.oberamsystems.slm.service.DocumentOcrService;
import de.oberamsystems.slm.service.DocumentOcrService.ExtractedReceipt;
import de.oberamsystems.slm.service.VaultDocumentStorageService;
import tools.jackson.databind.ObjectMapper;

@Component
public class ReceiptOcrJobHandler implements JobHandler<ReceiptOcrJob> {

	private record Payload(UUID documentId, UUID draftId, String filename, String contentType, boolean useAi) {
	}

	private final ReceiptOcrJobRepository jobRepo;
	private final ReceiptOcrDraftRepository draftRepo;
	private final VaultDocumentRepository documentRepo;
	private final VaultDocumentStorageService storageService;
	private final DocumentOcrService ocrService;
	private final AccountingBookService bookService;
	private final AccountingAccountRepository accountRepo;
	private final AccountingBankImportRuleService bankRuleService;
	private final ObjectMapper objectMapper;
	private final @Nullable PlatformTransactionManager transactionManager;

	public ReceiptOcrJobHandler(
			ReceiptOcrJobRepository jobRepo,
			ReceiptOcrDraftRepository draftRepo,
			VaultDocumentRepository documentRepo,
			VaultDocumentStorageService storageService,
			DocumentOcrService ocrService,
			AccountingBookService bookService,
			AccountingAccountRepository accountRepo,
			AccountingBankImportRuleService bankRuleService,
			ObjectMapper objectMapper,
			@Nullable PlatformTransactionManager transactionManager) {
		this.jobRepo = jobRepo;
		this.draftRepo = draftRepo;
		this.documentRepo = documentRepo;
		this.storageService = storageService;
		this.ocrService = ocrService;
		this.bookService = bookService;
		this.accountRepo = accountRepo;
		this.bankRuleService = bankRuleService;
		this.objectMapper = objectMapper;
		this.transactionManager = transactionManager;
	}

	@Override
	public Class<ReceiptOcrJob> getJobClass() {
		return ReceiptOcrJob.class;
	}

	@Override
	public String getJobType() {
		return ReceiptOcrJob.JOB_TYPE;
	}

	@Override
	public JobOutcome execute(UUID jobId) throws Exception {
		@Nullable Payload payload = claimAndLoadPayload(jobId);
		if (payload == null) {
			throw new IllegalStateException("Receipt draft or document was deleted before OCR started.");
		}
		VaultDocument doc = storageService.getDocument(payload.documentId());
		byte[] bytes = storageService.loadBytes(doc);

		// Transaction-free PDFBox / Tesseract / PaddleOCR / Vision-LLM extraction
		ExtractedReceipt extracted = ocrService.extractReceipt(
				bytes, payload.contentType(), payload.filename(), payload.useAi());

		persistExtractedDraft(jobId, payload, extracted);
		String totalStr = extracted.totalAmount() != null
				? extracted.totalAmount().toPlainString() + " " + extracted.currency()
				: "amount pending";
		return JobOutcome.completed("Extracted receipt (" + (extracted.merchantName() != null ? extracted.merchantName() : payload.filename())
				+ ", " + totalStr + ") via " + extracted.extractionMode() + ".");
	}

	@Override
	public void onFailed(UUID jobId, String errorMessage) {
		Runnable updater = () -> jobRepo.findWithDetailsById(jobId).ifPresent(j -> {
			ReceiptOcrDraft draft = j.getReceiptDraft();
			if (draft != null) {
				draft.setStatus(ReceiptDraftStatus.FAILED);
				draft.setErrorMessage(errorMessage);
				draftRepo.save(draft);
			}
		});
		if (transactionManager != null) {
			new TransactionTemplate(transactionManager).executeWithoutResult(s -> updater.run());
		} else {
			updater.run();
		}
	}

	@Override
	public @Nullable String resolveResultUrl(ReceiptOcrJob job) {
		return "/accounting/receipts";
	}

	private @Nullable Payload claimAndLoadPayload(UUID jobId) {
		if (transactionManager != null) {
			Optional<Payload> opt = new TransactionTemplate(transactionManager)
					.execute(s -> Optional.ofNullable(doLoadPayload(jobId)));
			return opt != null ? opt.orElse(null) : null;
		}
		return doLoadPayload(jobId);
	}

	private @Nullable Payload doLoadPayload(UUID jobId) {
		ReceiptOcrJob job = jobRepo.findWithDetailsById(jobId).orElse(null);
		if (job == null) {
			return null;
		}
		VaultDocument doc = job.getVaultDocument();
		ReceiptOcrDraft draft = job.getReceiptDraft();
		UUID docId = doc != null ? doc.getId() : null;
		UUID draftId = draft != null ? draft.getId() : null;
		if (doc == null || draft == null || docId == null || draftId == null) {
			return null;
		}
		draft.setStatus(ReceiptDraftStatus.RUNNING);
		draftRepo.save(draft);
		return new Payload(docId, draftId, doc.getOriginalFilename(), doc.getContentType(), job.isUseAi());
	}

	private void persistExtractedDraft(UUID jobId, Payload payload, ExtractedReceipt extracted) {
		Runnable saver = () -> {
			if (extracted.extractedText() != null && !extracted.extractedText().isBlank()) {
				documentRepo.findById(payload.documentId()).ifPresent(doc -> {
					doc.setExtractedText(extracted.extractedText());
					if (extracted.merchantName() != null && (doc.getIssuer() == null || doc.getIssuer().isBlank())) {
						doc.setIssuer(extracted.merchantName());
					}
					if (extracted.receiptDate() != null) {
						doc.setDocumentDate(extracted.receiptDate());
					}
					documentRepo.save(doc);
				});
			}

			ReceiptOcrDraft draft = draftRepo.findById(payload.draftId()).orElse(null);
			if (draft == null) {
				return;
			}
			draft.setMerchantName(extracted.merchantName());
			draft.setReceiptDate(extracted.receiptDate());
			draft.setCurrency(extracted.currency());
			draft.setTotalAmount(extracted.totalAmount());
			draft.setVatAmount(extracted.vatAmount());
			draft.setVatRatePct(extracted.vatRatePct());
			draft.setTargetDomain(extracted.suggestedTargetDomain());
			try {
				draft.setLineItemsJson(objectMapper.writeValueAsString(extracted.lineItems()));
			} catch (Exception ignored) {
				draft.setLineItemsJson("[]");
			}

			// Auto-match existing Bank CSV Categorization Rules (ADR 050)
			try {
				AccountingBook book = bookService.getOrCreateDefaultBook();
				if (book.getId() != null) {
					List<AccountingAccount> accounts = accountRepo.findByBookIdAndPlaceholderFalseOrderByFullNameAsc(book.getId());
					Map<String, UUID> idByFullNameLower = new HashMap<>();
					Map<UUID, AccountingAccount> accById = new HashMap<>();
					String defaultPayment = null;
					for (AccountingAccount a : accounts) {
						if (a.getId() == null) {
							continue;
						}
						idByFullNameLower.put(a.getFullName().trim().toLowerCase(Locale.ROOT), a.getId());
						accById.put(a.getId(), a);
						if (defaultPayment == null && (a.getAccountType() == AccountType.BANK || a.getAccountType() == AccountType.CASH)) {
							if (a.getFullName().toLowerCase(Locale.ROOT).contains("giro")) {
								defaultPayment = a.getFullName();
							}
						}
					}
					if (defaultPayment == null) {
						defaultPayment = accounts.stream()
								.filter(a -> a.getAccountType() == AccountType.BANK || a.getAccountType() == AccountType.CASH)
								.map(AccountingAccount::getFullName)
								.findFirst()
								.orElse(null);
					}
					draft.setSuggestedPaymentAccount(defaultPayment);

					List<AccountingBankImportRule> activeRules = bankRuleService.listActive();
					BigDecimal signedExpense = extracted.totalAmount() != null
							? extracted.totalAmount().abs().negate()
							: new BigDecimal("-1.00");
					String desc = extracted.merchantName() != null ? extracted.merchantName() : "";
					RuleMatch match = bankRuleService.matchFirst(activeRules, desc, extracted.extractedText(), signedExpense, idByFullNameLower);
					if (match != null) {
						AccountingAccount matchedAcc = accById.get(match.accountId());
						if (matchedAcc != null) {
							draft.setSuggestedExpenseAccount(matchedAcc.getFullName());
							draft.setMatchedRuleName(match.ruleName());
							if (matchedAcc.isTaxRelated()) {
								draft.setTaxRelevant(true);
							}
						}
					}
				}
			} catch (Exception ignored) {
				// Best-effort auto-categorization
			}

			draft.setStatus(ReceiptDraftStatus.NEEDS_REVIEW);
			draft.setErrorMessage(null);
			draftRepo.save(draft);

			jobRepo.findById(jobId).ifPresent(j -> {
				j.setExtractionMode(extracted.extractionMode());
				j.setExtractedLineItemCount(extracted.lineItems().size());
				jobRepo.save(j);
			});
		};

		if (transactionManager != null) {
			new TransactionTemplate(transactionManager).executeWithoutResult(s -> saver.run());
		} else {
			saver.run();
		}
	}
}
