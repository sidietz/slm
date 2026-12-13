package de.oberamsystems.slm.controller;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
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
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingTransactionRepository;
import de.oberamsystems.slm.service.AccountingCsvService;
import de.oberamsystems.slm.service.AccountingCsvService.ImportResult;
import de.oberamsystems.slm.service.AccountingService;
import de.oberamsystems.slm.service.AccountingService.SplitInput;

@Controller
@RequestMapping("/accounting")
public class AccountingController {

	private final AccountingService accountingService;
	private final AccountingCsvService csvService;
	private final AccountingAccountRepository accountRepo;
	private final AccountingTransactionRepository transactionRepo;

	public AccountingController(
			AccountingService accountingService,
			AccountingCsvService csvService,
			AccountingAccountRepository accountRepo,
			AccountingTransactionRepository transactionRepo) {
		this.accountingService = accountingService;
		this.csvService = csvService;
		this.accountRepo = accountRepo;
		this.transactionRepo = transactionRepo;
	}

	@GetMapping
	public String overview(Model model) {
		model.addAttribute("summary", accountingService.getLedgerSummary());
		model.addAttribute("accountRows", accountingService.getAccountTreeRows());
		model.addAttribute("postableAccounts", accountRepo.findByPlaceholderFalseOrderByFullNameAsc());
		model.addAttribute("allAccounts", accountRepo.findAllByOrderByFullNameAsc());
		model.addAttribute("recentTransactions", transactionRepo.findAllWithSplitsOrderByEntryDateDesc()
				.stream().limit(25).toList());
		model.addAttribute("accountTypes", AccountType.values());
		model.addAttribute("today", LocalDate.now(TimeZoneConfig.getZoneId()).toString());
		return "accounting";
	}

	@GetMapping("/accounts/{id}")
	public String accountRegister(@PathVariable UUID id, Model model, RedirectAttributes redirectAttributes) {
		AccountingAccount account = accountRepo.findById(id).orElse(null);
		if (account == null) {
			redirectAttributes.addFlashAttribute("errorMessage", "Account not found.");
			return "redirect:/accounting";
		}

		var registerRows = accountingService.getRegisterRows(account);
		BigDecimal currentBalance = registerRows.isEmpty() ? BigDecimal.ZERO.setScale(2) : registerRows.get(0).runningBalance();

		model.addAttribute("account", account);
		model.addAttribute("registerRows", registerRows);
		model.addAttribute("currentBalance", currentBalance);
		model.addAttribute("postableAccounts", accountRepo.findByPlaceholderFalseOrderByFullNameAsc());
		model.addAttribute("today", LocalDate.now(TimeZoneConfig.getZoneId()).toString());
		return "accounting-register";
	}

	@PostMapping("/accounts")
	public String createAccount(
			@RequestParam(required = false) @Nullable UUID parentId,
			@RequestParam AccountType accountType,
			@RequestParam String name,
			@RequestParam(required = false) @Nullable String code,
			@RequestParam(required = false) @Nullable String description,
			@RequestParam(required = false) @Nullable String color,
			@RequestParam(required = false) @Nullable String notes,
			@RequestParam(defaultValue = "EUR") String currency,
			@RequestParam(defaultValue = "false") boolean placeholder,
			@RequestParam(defaultValue = "false") boolean hidden,
			@RequestParam(defaultValue = "false") boolean taxRelated,
			RedirectAttributes redirectAttributes) {
		try {
			AccountingAccount created = accountingService.createAccount(
					parentId, accountType, name, code, description, color, notes, currency, placeholder, hidden, taxRelated);
			redirectAttributes.addFlashAttribute("successMessage", "Created account: " + created.getFullName());
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/accounting";
	}

	@PostMapping("/transactions")
	public String recordTransaction(
			@RequestParam LocalDate entryDate,
			@RequestParam String description,
			@RequestParam(required = false) @Nullable String num,
			@RequestParam(required = false) @Nullable String notes,
			@RequestParam("splitAccountId") List<String> splitAccountIds,
			@RequestParam(value = "splitDebit", required = false) @Nullable List<String> splitDebits,
			@RequestParam(value = "splitCredit", required = false) @Nullable List<String> splitCredits,
			@RequestParam(value = "splitMemo", required = false) @Nullable List<String> splitMemos,
			@RequestParam(required = false) @Nullable UUID returnAccountId,
			RedirectAttributes redirectAttributes) {

		String redirectTarget = returnAccountId != null ? "redirect:/accounting/accounts/" + returnAccountId : "redirect:/accounting";
		try {
			List<SplitInput> splits = new ArrayList<>();
			for (int i = 0; i < splitAccountIds.size(); i++) {
				String accIdStr = splitAccountIds.get(i);
				if (accIdStr == null || accIdStr.isBlank()) {
					continue;
				}
				BigDecimal debit = parseDecimal(splitDebits, i);
				BigDecimal credit = parseDecimal(splitCredits, i);
				if (debit.compareTo(BigDecimal.ZERO) > 0 && credit.compareTo(BigDecimal.ZERO) > 0) {
					throw new IllegalArgumentException("Split row #" + (i + 1) + " cannot have both Debit and Credit.");
				}
				BigDecimal signed = debit.subtract(credit);
				if (signed.compareTo(BigDecimal.ZERO) == 0) {
					continue;
				}
				String memo = (splitMemos != null && i < splitMemos.size()) ? splitMemos.get(i) : null;
				splits.add(new SplitInput(UUID.fromString(accIdStr.trim()), signed, memo));
			}

			accountingService.recordTransaction(entryDate, description, num, notes, splits);
			redirectAttributes.addFlashAttribute("successMessage", "Recorded balanced transaction: " + description.trim());
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return redirectTarget;
	}

	@PostMapping("/transactions/{id}/delete")
	public String deleteTransaction(
			@PathVariable UUID id,
			@RequestParam(required = false) @Nullable UUID returnAccountId,
			RedirectAttributes redirectAttributes) {
		try {
			accountingService.deleteTransaction(id);
			redirectAttributes.addFlashAttribute("successMessage", "Transaction deleted.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return returnAccountId != null ? "redirect:/accounting/accounts/" + returnAccountId : "redirect:/accounting";
	}

	@PostMapping("/import-csv")
	public String importCsv(@RequestParam("file") MultipartFile file, RedirectAttributes redirectAttributes) {
		if (file.isEmpty()) {
			redirectAttributes.addFlashAttribute("errorMessage", "Please choose a GnuCash CSV file to import.");
			return "redirect:/accounting";
		}
		try {
			ImportResult res = csvService.importGnuCashAccountsCsv(file.getInputStream());
			redirectAttributes.addFlashAttribute("successMessage",
					String.format("Imported %d accounts (%d created, %d updated).", res.totalProcessed(), res.created(), res.updated()));
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "CSV import failed: " + ex.getMessage());
		}
		return "redirect:/accounting";
	}

	@PostMapping("/seed-gcca")
	public String seedGcca(RedirectAttributes redirectAttributes) {
		try {
			ImportResult res = csvService.seedGermanStandardChartOfAccounts();
			redirectAttributes.addFlashAttribute("successMessage",
					String.format("Loaded German standard Chart of Accounts (GCCA): %d created, %d updated.",
							res.created(), res.updated()));
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to load GCCA template: " + ex.getMessage());
		}
		return "redirect:/accounting";
	}

	@GetMapping("/export-csv")
	public ResponseEntity<byte[]> exportCsv() {
		String csv = csvService.exportGnuCashAccountsCsv();
		byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);

		HttpHeaders headers = new HttpHeaders();
		headers.setContentType(new MediaType("text", "csv", StandardCharsets.UTF_8));
		headers.setContentDisposition(ContentDisposition.attachment().filename("slm-accounts.csv").build());
		return ResponseEntity.ok().headers(headers).body(bytes);
	}

	private static BigDecimal parseDecimal(@Nullable List<String> list, int index) {
		if (list == null || index >= list.size()) {
			return BigDecimal.ZERO;
		}
		String raw = list.get(index);
		if (raw == null || raw.isBlank()) {
			return BigDecimal.ZERO;
		}
		return new BigDecimal(raw.trim().replace(',', '.'));
	}
}
