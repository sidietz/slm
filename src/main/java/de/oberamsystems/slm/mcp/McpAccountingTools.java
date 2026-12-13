package de.oberamsystems.slm.mcp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.AccountingTransactionRepository;
import de.oberamsystems.slm.service.AccountingService;
import de.oberamsystems.slm.service.AccountingService.AccountTreeRow;
import de.oberamsystems.slm.service.AccountingService.LedgerSummary;
import de.oberamsystems.slm.service.AccountingService.SplitInput;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
public class McpAccountingTools {

	private final AccountingService accountingService;
	private final AccountingTransactionRepository transactionRepo;
	private final ObjectMapper objectMapper;

	public McpAccountingTools(
			AccountingService accountingService,
			AccountingTransactionRepository transactionRepo,
			ObjectMapper objectMapper) {
		this.accountingService = accountingService;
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
