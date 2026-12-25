package de.oberamsystems.slm.mcp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingBankImportRule;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingBudget;
import de.oberamsystems.slm.model.AccountingScheduledTx;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingTemplate;
import de.oberamsystems.slm.model.AccountingTemplateLine;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.AccountingTransactionRepository;
import de.oberamsystems.slm.model.ReconcileState;
import de.oberamsystems.slm.service.AccountingBankImportRuleService;
import de.oberamsystems.slm.service.AccountingBookService;
import de.oberamsystems.slm.service.AccountingBookService.RolloverPreview;
import de.oberamsystems.slm.service.AccountingBookService.RolloverResult;
import de.oberamsystems.slm.service.AccountingBudgetService;
import de.oberamsystems.slm.service.AccountingBudgetService.BudgetOverview;
import de.oberamsystems.slm.service.AccountingReportService;
import de.oberamsystems.slm.service.AccountingReportService.DateWindow;
import de.oberamsystems.slm.service.AccountingReportService.FinancialReport;
import de.oberamsystems.slm.service.AccountingScheduledService;
import de.oberamsystems.slm.service.AccountingService;
import de.oberamsystems.slm.service.AccountingService.AccountTreeRow;
import de.oberamsystems.slm.service.AccountingService.LedgerSummary;
import de.oberamsystems.slm.service.AccountingService.SplitInput;
import de.oberamsystems.slm.service.AccountingTemplateService;
import de.oberamsystems.slm.service.AccountingYearEndService;
import de.oberamsystems.slm.service.AccountingYearEndService.YearEndPreview;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
public class McpAccountingTools {

	private final AccountingService accountingService;
	private final AccountingBookService bookService;
	private final AccountingTemplateService templateService;
	private final AccountingReportService reportService;
	private final AccountingScheduledService scheduledService;
	private final AccountingBankImportRuleService bankImportRuleService;
	private final AccountingBudgetService budgetService;
	private final AccountingYearEndService yearEndService;
	private final AccountingTransactionRepository transactionRepo;
	private final ObjectMapper objectMapper;

	public McpAccountingTools(
			AccountingService accountingService,
			AccountingBookService bookService,
			AccountingTemplateService templateService,
			AccountingReportService reportService,
			AccountingScheduledService scheduledService,
			AccountingBankImportRuleService bankImportRuleService,
			AccountingBudgetService budgetService,
			AccountingYearEndService yearEndService,
			AccountingTransactionRepository transactionRepo,
			ObjectMapper objectMapper) {
		this.accountingService = accountingService;
		this.bookService = bookService;
		this.templateService = templateService;
		this.reportService = reportService;
		this.scheduledService = scheduledService;
		this.bankImportRuleService = bankImportRuleService;
		this.budgetService = budgetService;
		this.yearEndService = yearEndService;
		this.transactionRepo = transactionRepo;
		this.objectMapper = objectMapper;
	}

	@Tool(description = "List double-entry accounting accounts with full hierarchical path (e.g. 'Fremdkapital:Kredite:BAFöG', 'Erträge:BAFöG'), type, placeholder flag, and current rollup balance. Always use fullName to disambiguate accounts with identical short names.")
	public List<Map<String, Object>> listAccountingAccounts(
			@ToolParam(description = "Optional account type filter: ASSET, BANK, CASH, CREDIT, LIABILITY, INCOME, EXPENSE, EQUITY", required = false) @Nullable String accountType,
			@ToolParam(description = "Optional case-insensitive search substring matching fullName or description", required = false) @Nullable String search,
			@ToolParam(description = "Include placeholder grouping accounts (default false)", required = false) @Nullable Boolean includePlaceholders) {

		AccountType typeFilter = (accountType != null && !accountType.isBlank())
				? AccountType.valueOf(accountType.trim().toUpperCase(Locale.ROOT))
				: null;
		String needle = (search != null && !search.isBlank()) ? search.trim().toLowerCase(Locale.ROOT) : null;
		boolean showPlaceholders = Boolean.TRUE.equals(includePlaceholders);

		return accountingService.getAccountTreeRows().stream()
				.filter(row -> showPlaceholders || !row.account().isPlaceholder())
				.filter(row -> typeFilter == null || row.account().getAccountType() == typeFilter)
				.filter(row -> needle == null
						|| row.account().getFullName().toLowerCase(Locale.ROOT).contains(needle)
						|| (row.account().getDescription() != null
								&& row.account().getDescription().toLowerCase(Locale.ROOT).contains(needle)))
				.map(this::toAccountMap)
				.collect(Collectors.toList());
	}

	@Tool(description = "Get overall double-entry accounting summary: net worth, total assets, total liabilities, and current month income/expense/net cash flow")
	public Map<String, Object> getAccountingSummary() {
		LedgerSummary s = accountingService.getLedgerSummary();
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("netWorth", s.netWorth());
		res.put("totalAssets", s.totalAssets());
		res.put("totalLiabilities", s.totalLiabilities());
		res.put("monthIncome", s.monthIncome());
		res.put("monthExpense", s.monthExpense());
		res.put("monthNet", s.monthNet());
		res.put("accountCount", s.accountCount());
		res.put("transactionCount", s.transactionCount());
		return res;
	}

	@Tool(description = "List recent double-entry ledger transactions ordered by date descending, optionally filtered by an account's fullName")
	public List<Map<String, Object>> listLedgerTransactions(
			@ToolParam(description = "Optional fullName of an account to filter transactions by", required = false) @Nullable String accountFullName,
			@ToolParam(description = "Maximum number of transactions to return (default 20)", required = false) @Nullable Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 20;
		String filterLower = (accountFullName != null && !accountFullName.isBlank())
				? accountFullName.trim().toLowerCase(Locale.ROOT)
				: null;

		return transactionRepo.findAllWithSplitsOrderByEntryDateDesc().stream()
				.filter(tx -> filterLower == null || tx.getSplits().stream()
						.anyMatch(sp -> sp.getAccount().getFullName().toLowerCase(Locale.ROOT).equals(filterLower)))
				.limit(max)
				.map(this::toTransactionMap)
				.collect(Collectors.toList());
	}

	@Tool(description = "Record a simple balanced 2-split double-entry transaction (debit one account, credit another for the same positive amount)")
	public Map<String, Object> recordLedgerTransfer(
			@ToolParam(description = "Transaction description (e.g. 'REWE Groceries')") String description,
			@ToolParam(description = "Full path of the account to DEBIT (e.g. 'Aufwendungen:Lebensmittel' for an expense, or 'Aktiva:Barvermögen:Girokonto' for income)") String debitAccountFullName,
			@ToolParam(description = "Full path of the account to CREDIT (e.g. 'Aktiva:Barvermögen:Girokonto' for an expense, or 'Erträge:Gehalt:Gehalt' for income)") String creditAccountFullName,
			@ToolParam(description = "Positive transaction amount in EUR (e.g. 42.50)") BigDecimal amount,
			@ToolParam(description = "Entry date in format YYYY-MM-DD (optional, defaults to today)", required = false) @Nullable String entryDateStr,
			@ToolParam(description = "Optional memo", required = false) @Nullable String memo,
			@ToolParam(description = "Optional reference/receipt number", required = false) @Nullable String num) {

		if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
			throw new IllegalArgumentException("Amount must be positive.");
		}
		LocalDate date = (entryDateStr != null && !entryDateStr.isBlank())
				? LocalDate.parse(entryDateStr.trim())
				: LocalDate.now(TimeZoneConfig.getZoneId());

		AccountingAccount debitAcc = accountingService.resolveAccountByIdOrFullName(null, debitAccountFullName);
		AccountingAccount creditAcc = accountingService.resolveAccountByIdOrFullName(null, creditAccountFullName);

		List<SplitInput> splits = List.of(
				new SplitInput(Objects.requireNonNull(debitAcc.getId()), amount, memo),
				new SplitInput(Objects.requireNonNull(creditAcc.getId()), amount.negate(), memo));

		AccountingTransaction tx = accountingService.recordTransaction(date, description, num, null, splits);
		Map<String, Object> res = toTransactionMap(tx);
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Record a multi-split double-entry transaction (3+ splits, e.g. BAföG 50/50 grant+loan payout or gross-to-net salary). Splits JSON must be an array of objects with accountFullName (or accountId), signed amount (+Debit / -Credit) summing to 0.00, and optional memo.")
	public Map<String, Object> recordMultiSplitTransaction(
			@ToolParam(description = "Transaction description (e.g. 'BAföG Dezember 2026')") String description,
			@ToolParam(description = "JSON array of splits, e.g. [{\"accountFullName\":\"Aktiva:Barvermögen:Girokonto\",\"amount\":934.00},{\"accountFullName\":\"Erträge:BAFöG\",\"amount\":-467.00,\"memo\":\"Zuschuss\"},{\"accountFullName\":\"Fremdkapital:Kredite:BAFöG\",\"amount\":-467.00,\"memo\":\"Darlehensanteil\"}]") String splitsJson,
			@ToolParam(description = "Entry date in format YYYY-MM-DD (optional, defaults to today)", required = false) @Nullable String entryDateStr,
			@ToolParam(description = "Optional reference/receipt number", required = false) @Nullable String num,
			@ToolParam(description = "Optional transaction notes", required = false) @Nullable String notes) {

		LocalDate date = (entryDateStr != null && !entryDateStr.isBlank())
				? LocalDate.parse(entryDateStr.trim())
				: LocalDate.now(TimeZoneConfig.getZoneId());

		List<Map<String, Object>> rawSplits = objectMapper.readValue(
				splitsJson, new TypeReference<List<Map<String, Object>>>() {});
		List<SplitInput> splits = new ArrayList<>();
		for (Map<String, Object> item : rawSplits) {
			String accId = item.get("accountId") != null ? String.valueOf(item.get("accountId")) : null;
			String accFullName = item.get("accountFullName") != null ? String.valueOf(item.get("accountFullName")) : null;
			Object amtObj = item.get("amount");
			if (amtObj == null) {
				throw new IllegalArgumentException("Each split must include an 'amount' field.");
			}
			BigDecimal amt = new BigDecimal(String.valueOf(amtObj));
			String memo = item.get("memo") != null ? String.valueOf(item.get("memo")) : null;
			AccountingAccount acc = accountingService.resolveAccountByIdOrFullName(accId, accFullName);
			splits.add(new SplitInput(Objects.requireNonNull(acc.getId()), amt, memo));
		}

		AccountingTransaction tx = accountingService.recordTransaction(date, description, num, notes, splits);
		Map<String, Object> res = toTransactionMap(tx);
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "List all saved reusable multi-split accounting templates (e.g. 'BAföG 50/50 Payout') with their split lines")
	public List<Map<String, Object>> listAccountingTemplates() {
		return templateService.listTemplates().stream()
				.map(this::toTemplateMap)
				.collect(Collectors.toList());
	}

	@Tool(description = "Apply a saved multi-split accounting template (e.g. 'BAföG 50/50 Payout') with a total amount to record a balanced transaction")
	public Map<String, Object> applyAccountingTemplate(
			@ToolParam(description = "Name of the saved template (use listAccountingTemplates to look up)") String templateName,
			@ToolParam(description = "Positive total amount in EUR for percentage-based templates (e.g. 934.00)", required = false) @Nullable BigDecimal totalAmount,
			@ToolParam(description = "Entry date in format YYYY-MM-DD (optional, defaults to today)", required = false) @Nullable String entryDateStr,
			@ToolParam(description = "Optional custom transaction description overriding the template default", required = false) @Nullable String descriptionOverride,
			@ToolParam(description = "Optional reference/receipt number", required = false) @Nullable String num) {

		LocalDate date = (entryDateStr != null && !entryDateStr.isBlank())
				? LocalDate.parse(entryDateStr.trim())
				: LocalDate.now(TimeZoneConfig.getZoneId());
		AccountingTransaction tx = templateService.applyTemplate(null, templateName, totalAmount, date, descriptionOverride, num);
		Map<String, Object> res = toTransactionMap(tx);
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Generate a Balance Sheet and Income Statement financial report for a period (MTD, LAST_MONTH, QUARTER, YTD, LAST_YEAR, ALL, or CUSTOM with from/to dates)")
	public Map<String, Object> getFinancialReport(
			@ToolParam(description = "Period key: MTD, LAST_MONTH, QUARTER, YTD, LAST_YEAR, ALL, or CUSTOM (default MTD)", required = false) @Nullable String periodKey,
			@ToolParam(description = "Optional start date YYYY-MM-DD (used when periodKey=CUSTOM)", required = false) @Nullable String fromDateStr,
			@ToolParam(description = "Optional end date YYYY-MM-DD (used when periodKey=CUSTOM)", required = false) @Nullable String toDateStr) {

		LocalDate from = (fromDateStr != null && !fromDateStr.isBlank()) ? LocalDate.parse(fromDateStr.trim()) : null;
		LocalDate to = (toDateStr != null && !toDateStr.isBlank()) ? LocalDate.parse(toDateStr.trim()) : null;
		DateWindow window = reportService.resolveWindow(periodKey, from, to);
		FinancialReport report = reportService.buildReport(window);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("period", report.window().label());
		res.put("from", report.window().from().toString());
		res.put("to", report.window().to().toString());
		res.put("totalAssets", report.totalAssets());
		res.put("totalLiabilities", report.totalLiabilities());
		res.put("netWorth", report.netWorth());
		res.put("totalIncome", report.totalIncome());
		res.put("totalExpense", report.totalExpense());
		res.put("netSavings", report.netSavings());
		res.put("savingsRatePercent", report.savingsRatePercent());
		res.put("expenseBreakdown", report.expenseBreakdown().stream().map(c -> Map.of(
				"category", c.category(),
				"amount", c.amount(),
				"sharePercent", c.sharePercent())).toList());
		return res;
	}

	@Tool(description = "Search double-entry ledger transactions across all accounts by keyword, account subtree fullName, date range, or reconciliation state")
	public List<Map<String, Object>> searchLedgerTransactions(
			@ToolParam(description = "Optional keyword matching description, memo, or ref", required = false) @Nullable String query,
			@ToolParam(description = "Optional account fullName (matches account and all descendants)", required = false) @Nullable String accountFullName,
			@ToolParam(description = "Optional start date YYYY-MM-DD", required = false) @Nullable String fromDateStr,
			@ToolParam(description = "Optional end date YYYY-MM-DD", required = false) @Nullable String toDateStr,
			@ToolParam(description = "Optional reconcile state filter: NEW, CLEARED, or RECONCILED", required = false) @Nullable String reconcileState,
			@ToolParam(description = "Maximum number of transactions to return (default 20)", required = false) @Nullable Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 20;
		UUID accountId = null;
		if (accountFullName != null && !accountFullName.isBlank()) {
			accountId = accountingService.resolveAccountByIdOrFullName(null, accountFullName).getId();
		}
		LocalDate from = (fromDateStr != null && !fromDateStr.isBlank()) ? LocalDate.parse(fromDateStr.trim()) : null;
		LocalDate to = (toDateStr != null && !toDateStr.isBlank()) ? LocalDate.parse(toDateStr.trim()) : null;
		ReconcileState state = (reconcileState != null && !reconcileState.isBlank())
				? ReconcileState.valueOf(reconcileState.trim().toUpperCase(Locale.ROOT))
				: null;

		return accountingService.searchTransactions(query, accountId, from, to, null, null, state).stream()
				.limit(max)
				.map(this::toTransactionMap)
				.collect(Collectors.toList());
	}

	@Tool(description = "Update the reconciliation state of a ledger split by its UUID (NEW, CLEARED, or RECONCILED)")
	public Map<String, Object> updateSplitReconcileState(
			@ToolParam(description = "UUID of the accounting split") String splitId,
			@ToolParam(description = "New state: NEW, CLEARED, or RECONCILED") String state) {
		ReconcileState newState = ReconcileState.valueOf(state.trim().toUpperCase(Locale.ROOT));
		AccountingSplit updated = accountingService.updateSplitReconcileState(UUID.fromString(splitId.trim()), newState);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("splitId", String.valueOf(updated.getId()));
		res.put("accountFullName", updated.getAccount().getFullName());
		res.put("reconcileState", updated.getReconcileState().name());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "List all configured recurring/scheduled double-entry transactions with their frequency, next run date, and whether they are currently due")
	public List<Map<String, Object>> listScheduledTransactions(
			@ToolParam(description = "If true, return only active schedules due today or overdue (default false)", required = false) @Nullable Boolean dueOnly) {
		List<AccountingScheduledTx> list = Boolean.TRUE.equals(dueOnly)
				? scheduledService.getDueSchedules()
				: scheduledService.listAll();
		return list.stream().map(s -> {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("id", String.valueOf(s.getId()));
			m.put("name", s.getName());
			m.put("templateName", s.getTemplate().getName());
			m.put("frequency", s.getFrequency().name());
			m.put("defaultAmount", s.getAmount());
			m.put("nextRunDate", s.getNextRunDate().toString());
			m.put("lastRunDate", s.getLastRunDate() != null ? s.getLastRunDate().toString() : null);
			m.put("active", s.isActive());
			m.put("autoPost", s.isAutoPost());
			return m;
		}).collect(Collectors.toList());
	}

	@Tool(description = "Post all active scheduled double-entry transactions that are due on or before today (or a specified date) and advance their next run dates")
	public Map<String, Object> postDueScheduledTransactions(
			@ToolParam(description = "Optional cutoff date YYYY-MM-DD (defaults to today)", required = false) @Nullable String asOfDateStr) {
		LocalDate asOf = (asOfDateStr != null && !asOfDateStr.isBlank())
				? LocalDate.parse(asOfDateStr.trim())
				: LocalDate.now(TimeZoneConfig.getZoneId());
		List<AccountingTransaction> posted = scheduledService.postAllDue(asOf);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("postedCount", posted.size());
		res.put("transactions", posted.stream().map(this::toTransactionMap).toList());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Get account budgets vs. actual spending for a given year and optional month (omit month for yearly budgets)")
	public Map<String, Object> listBudgets(
			@ToolParam(description = "Budget year, e.g. 2026 (optional, defaults to current year)", required = false) @Nullable Integer year,
			@ToolParam(description = "Optional month 1-12 for monthly budgets; omit for yearly budgets", required = false) @Nullable Integer month) {
		int y = (year != null) ? year : LocalDate.now(TimeZoneConfig.getZoneId()).getYear();
		BudgetOverview ov = budgetService.getBudgetOverview(y, month);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("year", ov.year());
		res.put("month", ov.month());
		res.put("totalTarget", ov.totalTarget());
		res.put("totalActual", ov.totalActual());
		res.put("totalRemaining", ov.totalRemaining());
		res.put("overBudgetCount", ov.overBudgetCount());
		res.put("rows", ov.rows().stream().map(r -> {
			Map<String, Object> rm = new LinkedHashMap<>();
			rm.put("accountFullName", r.accountFullName());
			rm.put("targetAmount", r.targetAmount());
			rm.put("actualAmount", r.actualAmount());
			rm.put("remainingAmount", r.remainingAmount());
			rm.put("percentUsed", r.percentUsed());
			rm.put("overBudget", r.overBudget());
			return rm;
		}).toList());
		return res;
	}

	@Tool(description = "Create or update a monthly or yearly budget target for a double-entry account")
	public Map<String, Object> setBudget(
			@ToolParam(description = "Full hierarchical path of the account (e.g. 'Aufwendungen:Lebensmittel')") String accountFullName,
			@ToolParam(description = "Budget year (e.g. 2026)") int year,
			@ToolParam(description = "Optional month 1-12; omit for a yearly budget", required = false) @Nullable Integer month,
			@ToolParam(description = "Target budget amount in EUR (e.g. 400.00)") BigDecimal targetAmount,
			@ToolParam(description = "Optional notes", required = false) @Nullable String notes) {
		AccountingAccount acc = accountingService.resolveAccountByIdOrFullName(null, accountFullName);
		AccountingBudget saved = budgetService.setBudget(Objects.requireNonNull(acc.getId()), year, month, targetAmount, notes);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", String.valueOf(saved.getId()));
		res.put("accountFullName", acc.getFullName());
		res.put("year", saved.getBudgetYear());
		res.put("month", saved.getBudgetMonth());
		res.put("targetAmount", saved.getTargetAmount());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Preview the fiscal year-end closing entry for a given year (non-zero Income and Expense accounts and net profit/loss to transfer to Equity)")
	public Map<String, Object> previewYearEndClose(
			@ToolParam(description = "Fiscal year to preview (e.g. 2026)") int year) {
		YearEndPreview p = yearEndService.previewClosing(year);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("year", p.year());
		res.put("closingDate", p.closingDate().toString());
		res.put("totalIncome", p.totalIncome());
		res.put("totalExpense", p.totalExpense());
		res.put("netResult", p.netResult());
		res.put("incomeAccountsCount", p.incomeLines().size());
		res.put("expenseAccountsCount", p.expenseLines().size());
		return res;
	}

	@Tool(description = "List all fiscal year accounting books ordered newest first, with closed status, account count, transaction count, and net worth")
	public List<Map<String, Object>> listFiscalYears() {
		return bookService.listBooks().stream().map(book -> {
			UUID bookId = Objects.requireNonNull(book.getId());
			LedgerSummary s = accountingService.getLedgerSummary(bookId);
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("id", bookId.toString());
			m.put("fiscalYear", book.getFiscalYear());
			m.put("name", book.getName());
			m.put("closed", book.isClosed());
			m.put("accountCount", s.accountCount());
			m.put("transactionCount", s.transactionCount());
			m.put("netWorth", s.netWorth());
			return m;
		}).collect(Collectors.toList());
	}

	@Tool(description = "Preview closing a fiscal year and opening the next year (shows accounts to clone and Balance Sheet opening balances to carry forward via Anfangsbestand)")
	public Map<String, Object> previewFiscalYearRollover(
			@ToolParam(description = "Source fiscal year to close (e.g. 2025)") int sourceYear) {
		RolloverPreview p = bookService.previewRollover(sourceYear);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("sourceYear", p.sourceYear());
		res.put("targetYear", p.targetYear());
		res.put("targetAlreadyExists", p.targetAlreadyExists());
		res.put("accountsToCopy", p.accountsToCopy());
		res.put("templatesToCopy", p.templatesToCopy());
		res.put("schedulesToCopy", p.schedulesToCopy());
		res.put("defaultOpeningEquityFullName", p.defaultOpeningEquityFullName());
		res.put("openingEquityDisplayBalance", p.openingEquityDisplayBalance());
		res.put("carryForwardCount", p.carryForwardLines().size());
		res.put("carryForwardLines", p.carryForwardLines().stream().map(l -> Map.of(
				"accountFullName", l.accountFullName(),
				"accountType", l.accountType().name(),
				"balance", l.displayEndingBalance())).toList());
		return res;
	}

	@Tool(description = "Atomically close a fiscal year (locking it as read-only) and open the next fiscal year by cloning all accounts, templates, active schedules, and carrying forward all Balance Sheet ending balances via Anfangsbestand")
	public Map<String, Object> closeAndOpenNextFiscalYear(
			@ToolParam(description = "Source fiscal year to close (e.g. 2025)") int sourceYear,
			@ToolParam(description = "Optional fullName of the EQUITY opening balance account (e.g. 'Anfangsbestand'); auto-detected if omitted", required = false) @Nullable String openingEquityAccountFullName,
			@ToolParam(description = "Whether to post a Dec 31 closing entry in the source year before locking (default true)", required = false) @Nullable Boolean postClosingEntry) {
		UUID openingEquityId = null;
		if (openingEquityAccountFullName != null && !openingEquityAccountFullName.isBlank()) {
			AccountingBook src = bookService.resolveBook(sourceYear);
			AccountingAccount acc = accountingService.resolveAccountByIdOrFullName(
					Objects.requireNonNull(src.getId()), null, openingEquityAccountFullName);
			openingEquityId = acc.getId();
		}
		boolean closePnl = postClosingEntry == null || postClosingEntry;
		RolloverResult r = bookService.closeAndOpenNextYear(sourceYear, openingEquityId, closePnl);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("sourceYear", r.sourceYear());
		res.put("targetYear", r.targetYear());
		res.put("accountsCopied", r.accountsCopied());
		res.put("openingBalancesCarried", r.openingBalancesCarried());
		res.put("templatesCopied", r.templatesCopied());
		res.put("schedulesCopied", r.schedulesCopied());
		res.put("contractsRelinked", r.contractsRelinked());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "List all configured Bank CSV auto-categorization rules ordered by priority ascending then name ascending")
	public List<Map<String, Object>> listBankImportRules() {
		return bankImportRuleService.listAll().stream().map(r -> {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("id", String.valueOf(r.getId()));
			m.put("name", r.getName());
			m.put("pattern", r.getPattern());
			m.put("matchType", r.getMatchType());
			m.put("direction", r.getDirection());
			m.put("targetAccountFullName", r.getTargetAccountFullName());
			m.put("priority", r.getPriority());
			m.put("active", r.isActive());
			return m;
		}).collect(Collectors.toList());
	}

	@Tool(description = "Create a persistent Bank CSV auto-categorization rule (CONTAINS or REGEX) mapping matching bank rows to a target Accounting account")
	public Map<String, Object> createBankImportRule(
			@ToolParam(description = "Human-readable rule name (e.g. 'REWE Groceries')") String name,
			@ToolParam(description = "Substring or regular expression pattern to match against bank description & memo") String pattern,
			@ToolParam(description = "Match mode: CONTAINS (default) or REGEX", required = false) @Nullable String matchType,
			@ToolParam(description = "Cash-flow direction filter: ANY (default), EXPENSE, or INCOME", required = false) @Nullable String direction,
			@ToolParam(description = "Target Accounting counter-account fullName (e.g. 'Aufwendungen:Lebensmittel')") String targetAccountFullName,
			@ToolParam(description = "Evaluation priority (lower runs first, default 100)", required = false) @Nullable Integer priority) {
		AccountingBankImportRule created = bankImportRuleService.createRule(
				name, pattern, matchType, direction, targetAccountFullName, priority);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", String.valueOf(created.getId()));
		res.put("name", created.getName());
		res.put("pattern", created.getPattern());
		res.put("matchType", created.getMatchType());
		res.put("direction", created.getDirection());
		res.put("targetAccountFullName", created.getTargetAccountFullName());
		res.put("priority", created.getPriority());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Delete a Bank CSV auto-categorization rule by UUID")
	public Map<String, Object> deleteBankImportRule(
			@ToolParam(description = "UUID of the bank import rule (resolve via listBankImportRules)") String ruleId) {
		bankImportRuleService.deleteRule(UUID.fromString(ruleId.trim()));
		return Map.of("ruleId", ruleId.trim(), "status", "DELETED");
	}

	private Map<String, Object> toTemplateMap(AccountingTemplate tpl) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", String.valueOf(tpl.getId()));
		m.put("name", tpl.getName());
		m.put("defaultDescription", tpl.getDefaultDescription());
		m.put("percentageBased", tpl.isPercentageBased());
		List<Map<String, Object>> lineList = new ArrayList<>();
		for (AccountingTemplateLine l : tpl.getLines()) {
			Map<String, Object> lm = new LinkedHashMap<>();
			lm.put("accountFullName", l.getAccount().getFullName());
			lm.put("percentage", l.getPercentage());
			lm.put("fixedAmount", l.getFixedAmount());
			lm.put("memo", l.getMemo());
			lineList.add(lm);
		}
		m.put("lines", lineList);
		return m;
	}

	private Map<String, Object> toAccountMap(AccountTreeRow row) {
		AccountingAccount a = row.account();
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", String.valueOf(a.getId()));
		m.put("fullName", a.getFullName());
		m.put("name", a.getName());
		m.put("accountType", a.getAccountType().name());
		m.put("placeholder", a.isPlaceholder());
		m.put("currency", a.getCurrency());
		m.put("description", a.getDescription());
		m.put("balance", row.rollupBalance());
		return m;
	}

	private Map<String, Object> toTransactionMap(AccountingTransaction tx) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", String.valueOf(tx.getId()));
		m.put("entryDate", tx.getEntryDate().toString());
		m.put("num", tx.getNum());
		m.put("description", tx.getDescription());
		List<Map<String, Object>> splitList = new ArrayList<>();
		for (AccountingSplit sp : tx.getSplits()) {
			Map<String, Object> sm = new LinkedHashMap<>();
			sm.put("accountFullName", sp.getAccount().getFullName());
			sm.put("accountType", sp.getAccount().getAccountType().name());
			sm.put("amount", sp.getAmount());
			sm.put("memo", sp.getMemo());
			splitList.add(sm);
		}
		m.put("splits", splitList);
		return m;
	}
}
