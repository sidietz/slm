package de.oberamsystems.slm.controller;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingAttachment;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.AccountingTransactionRepository;
import de.oberamsystems.slm.model.ReconcileState;
import de.oberamsystems.slm.model.ScheduleFrequency;
import de.oberamsystems.slm.service.AccountingAttachmentStorageService;
import de.oberamsystems.slm.service.AccountingBudgetService;
import de.oberamsystems.slm.service.AccountingCsvService;
import de.oberamsystems.slm.service.AccountingCsvService.ImportResult;
import de.oberamsystems.slm.service.AccountingGnuCashXmlService;
import de.oberamsystems.slm.service.AccountingGnuCashXmlService.XmlImportResult;
import de.oberamsystems.slm.service.AccountingReportService;
import de.oberamsystems.slm.service.AccountingReportService.DateWindow;
import de.oberamsystems.slm.service.AccountingReportService.FinancialReport;
import de.oberamsystems.slm.service.AccountingScheduledService;
import de.oberamsystems.slm.service.AccountingService;
import de.oberamsystems.slm.service.AccountingService.DescriptionSuggestion;
import de.oberamsystems.slm.service.AccountingService.SplitInput;
import de.oberamsystems.slm.service.AccountingTemplateService;
import de.oberamsystems.slm.service.AccountingTemplateService.TemplateLineInput;
import de.oberamsystems.slm.service.AccountingTransactionCsvService;
import de.oberamsystems.slm.service.AccountingTransactionCsvService.ParsedBankRow;
import de.oberamsystems.slm.service.AccountingYearEndService;

@Controller
@RequestMapping("/accounting")
public class AccountingController {

	private final AccountingService accountingService;
	private final AccountingCsvService csvService;
	private final AccountingGnuCashXmlService xmlService;
	private final AccountingTemplateService templateService;
	private final AccountingReportService reportService;
	private final AccountingTransactionCsvService txCsvService;
	private final AccountingScheduledService scheduledService;
	private final AccountingBudgetService budgetService;
	private final AccountingAttachmentStorageService attachmentService;
	private final AccountingYearEndService yearEndService;
	private final AccountingAccountRepository accountRepo;
	private final AccountingTransactionRepository transactionRepo;

	public AccountingController(
			AccountingService accountingService,
			AccountingCsvService csvService,
			AccountingGnuCashXmlService xmlService,
			AccountingTemplateService templateService,
			AccountingReportService reportService,
			AccountingTransactionCsvService txCsvService,
			AccountingScheduledService scheduledService,
			AccountingBudgetService budgetService,
			AccountingAttachmentStorageService attachmentService,
			AccountingYearEndService yearEndService,
			AccountingAccountRepository accountRepo,
			AccountingTransactionRepository transactionRepo) {
		this.accountingService = accountingService;
		this.csvService = csvService;
		this.xmlService = xmlService;
		this.templateService = templateService;
		this.reportService = reportService;
		this.txCsvService = txCsvService;
		this.scheduledService = scheduledService;
		this.budgetService = budgetService;
		this.attachmentService = attachmentService;
		this.yearEndService = yearEndService;
		this.accountRepo = accountRepo;
		this.transactionRepo = transactionRepo;
	}

	@GetMapping
	public String overview(Model model) {
		List<AccountingTransaction> recent = transactionRepo.findAllWithSplitsOrderByEntryDateDesc()
				.stream().limit(25).toList();
		Map<UUID, List<AccountingAttachment>> attachmentsByTx = new HashMap<>();
		for (AccountingTransaction tx : recent) {
			if (tx.getId() != null) {
				attachmentsByTx.put(tx.getId(), attachmentService.listForTransaction(tx.getId()));
			}
		}

		model.addAttribute("summary", accountingService.getLedgerSummary());
		model.addAttribute("accountRows", accountingService.getAccountTreeRows());
		model.addAttribute("postableAccounts", accountRepo.findByPlaceholderFalseOrderByFullNameAsc());
		model.addAttribute("allAccounts", accountRepo.findAllByOrderByFullNameAsc());
		model.addAttribute("templates", templateService.listTemplates());
		model.addAttribute("dueSchedules", scheduledService.getDueSchedules());
		model.addAttribute("recentTransactions", recent);
		model.addAttribute("attachmentsByTx", attachmentsByTx);
		model.addAttribute("accountTypes", AccountType.values());
		model.addAttribute("today", LocalDate.now(TimeZoneConfig.getZoneId()).toString());
		return "accounting";
	}

	@GetMapping("/accounts/{id}")
	public String accountRegister(
			@PathVariable UUID id,
			@RequestParam(required = false) @Nullable LocalDate statementDate,
			@RequestParam(required = false) @Nullable BigDecimal statementBalance,
			Model model,
			RedirectAttributes redirectAttributes) {
		AccountingAccount account = accountRepo.findById(id).orElse(null);
		if (account == null) {
			redirectAttributes.addFlashAttribute("errorMessage", "Account not found.");
			return "redirect:/accounting";
		}

		LocalDate effectiveStmtDate = statementDate != null ? statementDate : LocalDate.now(TimeZoneConfig.getZoneId());
		var registerRows = accountingService.getRegisterRows(account);
		BigDecimal currentBalance = registerRows.isEmpty() ? BigDecimal.ZERO.setScale(2) : registerRows.get(0).runningBalance();
		var reconcileSnap = accountingService.getReconciliationSnapshot(account, effectiveStmtDate);

		model.addAttribute("account", account);
		model.addAttribute("registerRows", registerRows);
		model.addAttribute("currentBalance", currentBalance);
		model.addAttribute("reconcileSnap", reconcileSnap);
		model.addAttribute("statementDate", effectiveStmtDate.toString());
		model.addAttribute("statementBalance", statementBalance);
		model.addAttribute("statementDifference",
				statementBalance != null ? statementBalance.subtract(reconcileSnap.clearedBalance()) : null);
		model.addAttribute("postableAccounts", accountRepo.findByPlaceholderFalseOrderByFullNameAsc());
		model.addAttribute("today", LocalDate.now(TimeZoneConfig.getZoneId()).toString());
		return "accounting-register";
	}

	@GetMapping("/reports")
	public String reports(
			@RequestParam(defaultValue = "MTD") String period,
			@RequestParam(required = false) @Nullable LocalDate from,
			@RequestParam(required = false) @Nullable LocalDate to,
			Model model) {
		DateWindow window = reportService.resolveWindow(period, from, to);
		FinancialReport report = reportService.buildReport(window);
		model.addAttribute("report", report);
		model.addAttribute("activePeriod", window.periodKey());
		model.addAttribute("fromDate", window.from().toString());
		model.addAttribute("toDate", window.to().toString());
		return "accounting-reports";
	}

	@GetMapping("/ledger")
	public String ledgerSearch(
			@RequestParam(required = false) @Nullable String q,
			@RequestParam(required = false) @Nullable UUID accountId,
			@RequestParam(required = false) @Nullable LocalDate from,
			@RequestParam(required = false) @Nullable LocalDate to,
			@RequestParam(required = false) @Nullable BigDecimal minAmount,
			@RequestParam(required = false) @Nullable BigDecimal maxAmount,
			@RequestParam(required = false) @Nullable ReconcileState reconcileState,
			Model model) {
		List<AccountingTransaction> transactions = accountingService.searchTransactions(
				q, accountId, from, to, minAmount, maxAmount, reconcileState);

		model.addAttribute("transactions", transactions);
		model.addAttribute("allAccounts", accountRepo.findAllByOrderByFullNameAsc());
		model.addAttribute("reconcileStates", ReconcileState.values());
		model.addAttribute("q", q);
		model.addAttribute("selectedAccountId", accountId);
		model.addAttribute("from", from != null ? from.toString() : null);
		model.addAttribute("to", to != null ? to.toString() : null);
		model.addAttribute("minAmount", minAmount);
		model.addAttribute("maxAmount", maxAmount);
		model.addAttribute("selectedReconcileState", reconcileState);
		return "accounting-ledger";
	}

	@GetMapping("/api/suggestions")
	@ResponseBody
	public List<DescriptionSuggestion> suggestions(@RequestParam(required = false) @Nullable String q) {
		return accountingService.getDescriptionSuggestions(q);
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

	@PostMapping("/splits/{id}/reconcile")
	public String toggleSplitReconcile(
			@PathVariable UUID id,
			@RequestParam UUID returnAccountId,
			RedirectAttributes redirectAttributes) {
		try {
			var sp = accountingService.cycleSplitReconcileState(id);
			redirectAttributes.addFlashAttribute("successMessage",
					"Split reconciliation status updated to " + sp.getReconcileState().getDisplayName() + ".");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/accounting/accounts/" + returnAccountId;
	}

	@PostMapping("/accounts/{id}/reconcile-finalize")
	public String finalizeReconciliation(
			@PathVariable UUID id,
			@RequestParam LocalDate statementDate,
			RedirectAttributes redirectAttributes) {
		try {
			int count = accountingService.finalizeReconciliation(id, statementDate);
			redirectAttributes.addFlashAttribute("successMessage",
					"Reconciled " + count + " cleared split(s) through " + statementDate + ".");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/accounting/accounts/" + id + "?statementDate=" + statementDate;
	}

	@PostMapping("/templates")
	public String createTemplate(
			@RequestParam String name,
			@RequestParam String defaultDescription,
			@RequestParam(required = false) @Nullable String notes,
			@RequestParam(defaultValue = "PERCENTAGE") String mode,
			@RequestParam("tplAccountId") List<String> accountIds,
			@RequestParam("tplValue") List<String> values,
			@RequestParam(value = "tplMemo", required = false) @Nullable List<String> memos,
			RedirectAttributes redirectAttributes) {
		try {
			boolean isPercent = "PERCENTAGE".equalsIgnoreCase(mode);
			List<TemplateLineInput> lines = new ArrayList<>();
			for (int i = 0; i < accountIds.size(); i++) {
				String accIdStr = accountIds.get(i);
				if (accIdStr == null || accIdStr.isBlank()) {
					continue;
				}
				BigDecimal val = parseDecimal(values, i);
				if (val.compareTo(BigDecimal.ZERO) == 0) {
					continue;
				}
				String memo = (memos != null && i < memos.size()) ? memos.get(i) : null;
				lines.add(new TemplateLineInput(
						UUID.fromString(accIdStr.trim()),
						isPercent ? val : null,
						isPercent ? null : val,
						memo));
			}
			var tpl = templateService.createTemplate(name, defaultDescription, notes, lines);
			redirectAttributes.addFlashAttribute("successMessage", "Created split template: " + tpl.getName());
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/accounting";
	}

	@PostMapping("/templates/seed-bafog")
	public String seedBafogTemplate(RedirectAttributes redirectAttributes) {
		try {
			var tpl = templateService.createBafogPreset();
			redirectAttributes.addFlashAttribute("successMessage", "Ready to use template: " + tpl.getName());
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/accounting";
	}

	@PostMapping("/templates/{id}/apply")
	public String applyTemplate(
			@PathVariable UUID id,
			@RequestParam LocalDate entryDate,
			@RequestParam(required = false) @Nullable BigDecimal totalAmount,
			@RequestParam(required = false) @Nullable String descriptionOverride,
			@RequestParam(required = false) @Nullable String num,
			RedirectAttributes redirectAttributes) {
		try {
			var tx = templateService.applyTemplate(id, null, totalAmount, entryDate, descriptionOverride, num);
			redirectAttributes.addFlashAttribute("successMessage", "Booked transaction from template: " + tx.getDescription());
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/accounting";
	}

	@PostMapping("/templates/{id}/delete")
	public String deleteTemplate(@PathVariable UUID id, RedirectAttributes redirectAttributes) {
		try {
			templateService.deleteTemplate(id);
			redirectAttributes.addFlashAttribute("successMessage", "Template deleted.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/accounting";
	}

	@PostMapping("/import-csv")
	public String importCsv(@RequestParam("file") MultipartFile file, RedirectAttributes redirectAttributes) {
		if (accountRepo.count() > 0) {
			redirectAttributes.addFlashAttribute("errorMessage",
					"GnuCash Accounts CSV import is only allowed when no accounts exist yet.");
			return "redirect:/accounting";
		}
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

	@PostMapping("/import-gnucash-xml")
	public String importGnuCashXml(@RequestParam("file") MultipartFile file, RedirectAttributes redirectAttributes) {
		if (accountRepo.count() > 0 || transactionRepo.count() > 0) {
			redirectAttributes.addFlashAttribute("errorMessage",
					"GnuCash XML import is only allowed when no accounts or transactions exist yet.");
			return "redirect:/accounting";
		}
		if (file.isEmpty()) {
			redirectAttributes.addFlashAttribute("errorMessage", "Please choose a .gnucash or .xml file to import.");
			return "redirect:/accounting";
		}
		try {
			XmlImportResult res = xmlService.importGnuCashXml(file.getInputStream());
			redirectAttributes.addFlashAttribute("successMessage",
					String.format("Imported GnuCash book: %d accounts and %d transactions.",
							res.accountsImported(), res.transactionsImported()));
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "GnuCash XML import failed: " + ex.getMessage());
		}
		return "redirect:/accounting";
	}

	@PostMapping("/seed-gcca")
	public String seedGcca(RedirectAttributes redirectAttributes) {
		if (accountRepo.count() > 0) {
			redirectAttributes.addFlashAttribute("errorMessage",
					"German Standard (GCCA) Chart of Accounts can only be loaded when no accounts exist yet.");
			return "redirect:/accounting";
		}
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

	@GetMapping("/export-transactions-csv")
	public ResponseEntity<byte[]> exportTransactionsCsv(
			@RequestParam(required = false) @Nullable String q,
			@RequestParam(required = false) @Nullable UUID accountId,
			@RequestParam(required = false) @Nullable LocalDate from,
			@RequestParam(required = false) @Nullable LocalDate to) {
		List<AccountingTransaction> txs = accountingService.searchTransactions(q, accountId, from, to, null, null, null);
		String csv = txCsvService.exportTransactionsCsv(txs);
		byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);

		HttpHeaders headers = new HttpHeaders();
		headers.setContentType(new MediaType("text", "csv", StandardCharsets.UTF_8));
		headers.setContentDisposition(ContentDisposition.attachment().filename("slm-transactions.csv").build());
		return ResponseEntity.ok().headers(headers).body(bytes);
	}

	@GetMapping("/import-transactions")
	public String importTransactionsPage(Model model) {
		model.addAttribute("postableAccounts", accountRepo.findByPlaceholderFalseOrderByFullNameAsc());
		return "accounting-import";
	}

	@PostMapping("/import-transactions/preview")
	public String previewBankImport(
			@RequestParam("file") MultipartFile file,
			@RequestParam UUID targetAccountId,
			Model model,
			RedirectAttributes redirectAttributes) {
		if (file.isEmpty()) {
			redirectAttributes.addFlashAttribute("errorMessage", "Please choose a bank statement CSV file.");
			return "redirect:/accounting/import-transactions";
		}
		try {
			AccountingAccount targetAccount = accountRepo.findById(targetAccountId)
					.orElseThrow(() -> new IllegalArgumentException("Target account not found."));
			List<ParsedBankRow> rows = txCsvService.parseBankStatementCsv(file.getInputStream(), targetAccountId);
			model.addAttribute("targetAccount", targetAccount);
			model.addAttribute("parsedRows", rows);
			model.addAttribute("postableAccounts", accountRepo.findByPlaceholderFalseOrderByFullNameAsc());
			return "accounting-import";
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to parse CSV: " + ex.getMessage());
			return "redirect:/accounting/import-transactions";
		}
	}

	@PostMapping("/import-transactions/commit")
	public String commitBankImport(
			@RequestParam UUID targetAccountId,
			@RequestParam(value = "selectedRow", required = false) @Nullable List<Integer> selectedRows,
			@RequestParam("rowDate") List<String> rowDates,
			@RequestParam("rowDesc") List<String> rowDescs,
			@RequestParam("rowAmount") List<String> rowAmounts,
			@RequestParam(value = "rowMemo", required = false) @Nullable List<String> rowMemos,
			@RequestParam("rowCounterAccountId") List<String> rowCounterAccountIds,
			RedirectAttributes redirectAttributes) {
		if (selectedRows == null || selectedRows.isEmpty()) {
			redirectAttributes.addFlashAttribute("errorMessage", "No rows selected for import.");
			return "redirect:/accounting/import-transactions";
		}
		int imported = 0;
		try {
			for (Integer idx : selectedRows) {
				if (idx == null || idx < 0 || idx >= rowDates.size()) {
					continue;
				}
				String counterIdStr = rowCounterAccountIds.get(idx);
				if (counterIdStr == null || counterIdStr.isBlank()) {
					throw new IllegalArgumentException("Please select a counter account for row #" + (idx + 1) + ".");
				}
				LocalDate date = LocalDate.parse(rowDates.get(idx).trim());
				String desc = rowDescs.get(idx).trim();
				BigDecimal amount = new BigDecimal(rowAmounts.get(idx).trim());
				String memo = (rowMemos != null && idx < rowMemos.size()) ? rowMemos.get(idx) : null;
				UUID counterId = UUID.fromString(counterIdStr.trim());

				accountingService.recordTransaction(date, desc, null, null, List.of(
						new SplitInput(targetAccountId, amount, memo),
						new SplitInput(counterId, amount.negate(), memo)));
				imported++;
			}
			redirectAttributes.addFlashAttribute("successMessage", "Imported " + imported + " bank transactions.");
			return "redirect:/accounting/accounts/" + targetAccountId;
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Import failed after " + imported + " rows: " + ex.getMessage());
			return "redirect:/accounting/import-transactions";
		}
	}

	// ================= Phase 3: Scheduled / Recurring Transactions =================

	@GetMapping("/scheduled")
	public String scheduledPage(Model model) {
		model.addAttribute("schedules", scheduledService.listAll());
		model.addAttribute("dueSchedules", scheduledService.getDueSchedules());
		model.addAttribute("templates", templateService.listTemplates());
		model.addAttribute("frequencies", ScheduleFrequency.values());
		model.addAttribute("today", LocalDate.now(TimeZoneConfig.getZoneId()).toString());
		return "accounting-scheduled";
	}

	@PostMapping("/scheduled")
	public String createSchedule(
			@RequestParam String name,
			@RequestParam UUID templateId,
			@RequestParam(required = false) @Nullable BigDecimal defaultAmount,
			@RequestParam ScheduleFrequency frequency,
			@RequestParam LocalDate nextRunDate,
			@RequestParam(required = false) @Nullable LocalDate endDate,
			@RequestParam(required = false) @Nullable String notes,
			RedirectAttributes redirectAttributes) {
		try {
			var created = scheduledService.createSchedule(name, templateId, defaultAmount, frequency, nextRunDate, endDate, notes);
			redirectAttributes.addFlashAttribute("successMessage", "Created scheduled transaction: " + created.getName());
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/accounting/scheduled";
	}

	@PostMapping("/scheduled/{id}/toggle")
	public String toggleSchedule(@PathVariable UUID id, RedirectAttributes redirectAttributes) {
		try {
			var s = scheduledService.toggleActive(id);
			redirectAttributes.addFlashAttribute("successMessage",
					s.getName() + " is now " + (s.isActive() ? "active" : "paused") + ".");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/accounting/scheduled";
	}

	@PostMapping("/scheduled/{id}/post")
	public String postSingleSchedule(@PathVariable UUID id, RedirectAttributes redirectAttributes) {
		try {
			var tx = scheduledService.postSchedule(id);
			redirectAttributes.addFlashAttribute("successMessage", "Posted scheduled transaction: " + tx.getDescription());
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/accounting/scheduled";
	}

	@PostMapping("/scheduled/post-due")
	public String postAllDueSchedules(
			@RequestParam(defaultValue = "/accounting/scheduled") String returnTo,
			RedirectAttributes redirectAttributes) {
		try {
			var posted = scheduledService.postAllDue();
			redirectAttributes.addFlashAttribute("successMessage",
					"Posted " + posted.size() + " due scheduled transaction(s).");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		String safeReturn = ("/accounting".equals(returnTo) || "/accounting/scheduled".equals(returnTo))
				? returnTo : "/accounting/scheduled";
		return "redirect:" + safeReturn;
	}

	@PostMapping("/scheduled/{id}/delete")
	public String deleteSchedule(@PathVariable UUID id, RedirectAttributes redirectAttributes) {
		try {
			scheduledService.deleteSchedule(id);
			redirectAttributes.addFlashAttribute("successMessage", "Scheduled transaction deleted.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/accounting/scheduled";
	}

	// ================= Phase 3: Budgets =================

	@GetMapping("/budgets")
	public String budgetsPage(
			@RequestParam(required = false) @Nullable Integer year,
			@RequestParam(required = false) @Nullable Integer month,
			@RequestParam(defaultValue = "MONTHLY") String scope,
			Model model) {
		LocalDate today = LocalDate.now(TimeZoneConfig.getZoneId());
		int effectiveYear = year != null ? year : today.getYear();
		Integer effectiveMonth = "YEARLY".equalsIgnoreCase(scope) ? null : (month != null ? month : today.getMonthValue());

		model.addAttribute("overview", budgetService.getBudgetOverview(effectiveYear, effectiveMonth));
		model.addAttribute("scope", effectiveMonth == null ? "YEARLY" : "MONTHLY");
		model.addAttribute("selectedYear", effectiveYear);
		model.addAttribute("selectedMonth", effectiveMonth != null ? effectiveMonth : today.getMonthValue());
		model.addAttribute("allAccounts", accountRepo.findAllByOrderByFullNameAsc());
		return "accounting-budgets";
	}

	@PostMapping("/budgets")
	public String saveBudget(
			@RequestParam UUID accountId,
			@RequestParam int year,
			@RequestParam(required = false) @Nullable Integer month,
			@RequestParam(defaultValue = "MONTHLY") String scope,
			@RequestParam BigDecimal targetAmount,
			@RequestParam(required = false) @Nullable String notes,
			RedirectAttributes redirectAttributes) {
		Integer effectiveMonth = "YEARLY".equalsIgnoreCase(scope) ? null : month;
		try {
			budgetService.setBudget(accountId, year, effectiveMonth, targetAmount, notes);
			redirectAttributes.addFlashAttribute("successMessage", "Budget saved.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "YEARLY".equalsIgnoreCase(scope)
				? "redirect:/accounting/budgets?scope=YEARLY&year=" + year
				: "redirect:/accounting/budgets?scope=MONTHLY&year=" + year + "&month=" + effectiveMonth;
	}

	@PostMapping("/budgets/copy-previous")
	public String copyPreviousMonthBudgets(
			@RequestParam int year,
			@RequestParam int month,
			RedirectAttributes redirectAttributes) {
		try {
			int copied = budgetService.copyFromPreviousMonth(year, month);
			redirectAttributes.addFlashAttribute("successMessage",
					"Copied " + copied + " budget(s) from the previous month.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/accounting/budgets?scope=MONTHLY&year=" + year + "&month=" + month;
	}

	@PostMapping("/budgets/{id}/delete")
	public String deleteBudget(
			@PathVariable UUID id,
			@RequestParam int year,
			@RequestParam(required = false) @Nullable Integer month,
			@RequestParam(defaultValue = "MONTHLY") String scope,
			RedirectAttributes redirectAttributes) {
		try {
			budgetService.deleteBudget(id);
			redirectAttributes.addFlashAttribute("successMessage", "Budget removed.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "YEARLY".equalsIgnoreCase(scope)
				? "redirect:/accounting/budgets?scope=YEARLY&year=" + year
				: "redirect:/accounting/budgets?scope=MONTHLY&year=" + year + "&month=" + month;
	}

	// ================= Phase 3: Receipt Attachments (ADR 007) =================

	@PostMapping("/transactions/{id}/attachments")
	public String uploadAttachment(
			@PathVariable UUID id,
			@RequestParam("file") MultipartFile file,
			RedirectAttributes redirectAttributes) {
		try {
			var att = attachmentService.store(id, file);
			redirectAttributes.addFlashAttribute("successMessage", "Attached receipt: " + att.getOriginalFilename());
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Attachment upload failed: " + ex.getMessage());
		}
		return "redirect:/accounting";
	}

	@GetMapping("/attachments/{id}")
	public ResponseEntity<byte[]> downloadAttachment(@PathVariable UUID id) {
		try {
			AccountingAttachment att = attachmentService.getAttachment(id);
			byte[] bytes = attachmentService.loadBytes(att);
			HttpHeaders headers = new HttpHeaders();
			headers.setContentType(MediaType.parseMediaType(att.getContentType()));
			headers.setContentDisposition(ContentDisposition.inline().filename(att.getOriginalFilename()).build());
			return ResponseEntity.ok().headers(headers).body(bytes);
		} catch (Exception ex) {
			return ResponseEntity.notFound().build();
		}
	}

	@PostMapping("/attachments/{id}/delete")
	public String deleteAttachment(@PathVariable UUID id, RedirectAttributes redirectAttributes) {
		try {
			attachmentService.delete(id);
			redirectAttributes.addFlashAttribute("successMessage", "Attachment deleted.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/accounting";
	}

	// ================= Phase 3: Year-End Closing =================

	@GetMapping("/year-end-close")
	public String yearEndClosePage(
			@RequestParam(required = false) @Nullable Integer year,
			Model model) {
		int effectiveYear = year != null ? year : LocalDate.now(TimeZoneConfig.getZoneId()).getYear() - 1;
		List<AccountingAccount> equityAccounts = accountRepo.findByPlaceholderFalseOrderByFullNameAsc().stream()
				.filter(a -> a.getAccountType() == AccountType.EQUITY)
				.toList();
		model.addAttribute("preview", yearEndService.previewClosing(effectiveYear));
		model.addAttribute("selectedYear", effectiveYear);
		model.addAttribute("equityAccounts", equityAccounts);
		return "accounting-year-end";
	}

	@PostMapping("/year-end-close")
	public String executeYearEndClose(
			@RequestParam int year,
			@RequestParam UUID equityAccountId,
			RedirectAttributes redirectAttributes) {
		try {
			var tx = yearEndService.executeClosing(year, equityAccountId);
			redirectAttributes.addFlashAttribute("successMessage",
					"Posted year-end closing entry '" + tx.getDescription() + "' on " + tx.getEntryDate() + ".");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Year-end closing failed: " + ex.getMessage());
		}
		return "redirect:/accounting/year-end-close?year=" + year;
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
