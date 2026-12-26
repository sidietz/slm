package de.oberamsystems.slm.controller;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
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
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.ReceiptDraftStatus;
import de.oberamsystems.slm.model.ReceiptOcrJob;
import de.oberamsystems.slm.service.AccountingBookService;
import de.oberamsystems.slm.service.ReceiptOcrService;
import de.oberamsystems.slm.service.ReceiptOcrService.ReceiptUploadResult;
import de.oberamsystems.slm.service.job.JobExecutionService;

@Controller
@RequestMapping("/accounting/receipts")
public class ReceiptOcrController {

	private final ReceiptOcrService receiptOcrService;
	private final AccountingBookService bookService;
	private final AccountingAccountRepository accountRepo;
	private final JobExecutionService jobExecutionService;

	public ReceiptOcrController(
			ReceiptOcrService receiptOcrService,
			AccountingBookService bookService,
			AccountingAccountRepository accountRepo,
			JobExecutionService jobExecutionService) {
		this.receiptOcrService = receiptOcrService;
		this.bookService = bookService;
		this.accountRepo = accountRepo;
		this.jobExecutionService = jobExecutionService;
	}

	@GetMapping
	public String receiptsHub(@RequestParam(required = false) @Nullable ReceiptDraftStatus status, Model model) {
		AccountingBook book = bookService.getOrCreateDefaultBook();
		List<AccountingAccount> allAccounts = book.getId() != null
				? accountRepo.findByBookIdAndPlaceholderFalseOrderByFullNameAsc(book.getId())
				: List.of();
		List<AccountingAccount> expenseAccounts = allAccounts.stream()
				.filter(a -> a.getAccountType() == AccountType.EXPENSE || a.getAccountType() == AccountType.ASSET)
				.toList();
		List<AccountingAccount> paymentAccounts = allAccounts.stream()
				.filter(a -> a.getAccountType() == AccountType.BANK || a.getAccountType() == AccountType.CASH || a.getAccountType() == AccountType.CREDIT || a.getAccountType() == AccountType.LIABILITY)
				.toList();

		model.addAttribute("drafts", receiptOcrService.listDrafts(status));
		model.addAttribute("selectedStatus", status);
		model.addAttribute("statuses", ReceiptDraftStatus.values());
		model.addAttribute("activeBook", book);
		model.addAttribute("expenseAccounts", expenseAccounts);
		model.addAttribute("paymentAccounts", paymentAccounts.isEmpty() ? allAccounts : paymentAccounts);
		model.addAttribute("today", LocalDate.now(TimeZoneConfig.getZoneId()));
		model.addAttribute("jobsSnapshot", jobExecutionService.getQueueSnapshot(ReceiptOcrJob.JOB_TYPE, null));
		return "accounting-receipts";
	}

	@PostMapping("/upload")
	public String uploadReceipt(
			@RequestParam("file") MultipartFile file,
			@RequestParam(required = false, defaultValue = "true") boolean useAi,
			RedirectAttributes redirectAttributes) {
		try {
			ReceiptUploadResult res = receiptOcrService.uploadReceipt(file, useAi);
			redirectAttributes.addFlashAttribute("successMessage",
					"Receipt uploaded and queued for OCR extraction (queue #" + Math.max(1, res.queuePosition()) + ").");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/accounting/receipts";
	}

	@PostMapping("/{id}/book")
	public String bookDraft(
			@PathVariable UUID id,
			@RequestParam LocalDate entryDate,
			@RequestParam String description,
			@RequestParam UUID expenseAccountId,
			@RequestParam UUID paymentAccountId,
			@RequestParam BigDecimal amount,
			@RequestParam(required = false) @Nullable String memo,
			@RequestParam(required = false, defaultValue = "false") boolean taxRelevant,
			RedirectAttributes redirectAttributes) {
		try {
			receiptOcrService.bookDraftToAccounting(
					id, entryDate, description, expenseAccountId, paymentAccountId, amount, memo, taxRelevant);
			redirectAttributes.addFlashAttribute("successMessage",
					"Receipt booked into Accounting with file attached.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/accounting/receipts";
	}

	@PostMapping("/{id}/discard")
	public String discardDraft(@PathVariable UUID id, RedirectAttributes redirectAttributes) {
		try {
			receiptOcrService.discardDraft(id);
			redirectAttributes.addFlashAttribute("successMessage", "Receipt draft discarded.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/accounting/receipts";
	}
}
