package de.oberamsystems.slm.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBankImportRule;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.AccountingTransactionRepository;
import de.oberamsystems.slm.service.AccountingBankImportRuleService.RuleMatch;

@Service
public class AccountingTransactionCsvService {

	public static final String EXPORT_HEADER = "Date,Num,Description,Account,Memo,Debit,Credit,Reconcile";

	private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
			DateTimeFormatter.ISO_LOCAL_DATE,
			DateTimeFormatter.ofPattern("dd.MM.yyyy"),
			DateTimeFormatter.ofPattern("dd.MM.yy"),
			DateTimeFormatter.ofPattern("dd/MM/yyyy"),
			DateTimeFormatter.ofPattern("MM/dd/yyyy"));

	public record ParsedBankRow(
			int rowIndex,
			LocalDate entryDate,
			String description,
			BigDecimal amount,
			@Nullable String memo,
			boolean possibleDuplicate,
			@Nullable UUID suggestedCounterAccountId,
			@Nullable String matchedRuleName) {
	}

	private final AccountingTransactionRepository transactionRepo;
	private final AccountingAccountRepository accountRepo;
	private final AccountingService accountingService;
	private final AccountingBankImportRuleService bankImportRuleService;

	public AccountingTransactionCsvService(
			AccountingTransactionRepository transactionRepo,
			AccountingAccountRepository accountRepo,
			AccountingService accountingService,
			AccountingBankImportRuleService bankImportRuleService) {
		this.transactionRepo = transactionRepo;
		this.accountRepo = accountRepo;
		this.accountingService = accountingService;
		this.bankImportRuleService = bankImportRuleService;
	}

	public String exportTransactionsCsv(List<AccountingTransaction> transactions) {
		StringBuilder sb = new StringBuilder();
		sb.append(EXPORT_HEADER).append("\r\n");
		for (AccountingTransaction tx : transactions) {
			for (AccountingSplit sp : tx.getSplits()) {
				String debit = sp.getAmount().signum() > 0
						? sp.getAmount().setScale(2, RoundingMode.HALF_UP).toPlainString()
						: "";
				String credit = sp.getAmount().signum() < 0
						? sp.getAmount().abs().setScale(2, RoundingMode.HALF_UP).toPlainString()
						: "";
				sb.append(csvField(tx.getEntryDate().toString())).append(',')
						.append(csvField(tx.getNum())).append(',')
						.append(csvField(tx.getDescription())).append(',')
						.append(csvField(sp.getAccount().getFullName())).append(',')
						.append(csvField(sp.getMemo())).append(',')
						.append(debit).append(',')
						.append(credit).append(',')
						.append(sp.getReconcileState().getCode())
						.append("\r\n");
			}
		}
		return sb.toString();
	}

	public List<ParsedBankRow> parseBankStatementCsv(InputStream inputStream, UUID targetAccountId) throws IOException {
		// Build duplicate lookup set for target account: "YYYY-MM-DD|amount"
		Set<String> existingKeys = new HashSet<>();
		for (AccountingTransaction tx : transactionRepo.findByAccountIdOrderByEntryDateAsc(targetAccountId)) {
			for (AccountingSplit sp : tx.getSplits()) {
				if (targetAccountId.equals(sp.getAccount().getId())) {
					existingKeys.add(tx.getEntryDate() + "|" + sp.getAmount().setScale(2, RoundingMode.HALF_UP).toPlainString());
				}
			}
		}

		// Preload active categorization rules and target book's postable account lookup map
		List<AccountingBankImportRule> activeRules = bankImportRuleService.listActive();
		Map<String, UUID> accountIdsByFullNameLower = new HashMap<>();
		AccountingAccount targetAcc = accountRepo.findById(targetAccountId).orElse(null);
		List<AccountingAccount> candidateAccounts = (targetAcc != null && targetAcc.getBook().getId() != null)
				? accountRepo.findByBookIdAndPlaceholderFalseOrderByFullNameAsc(targetAcc.getBook().getId())
				: accountRepo.findByPlaceholderFalseOrderByFullNameAsc();
		for (AccountingAccount acc : candidateAccounts) {
			if (acc.getId() != null && !acc.getId().equals(targetAccountId)) {
				accountIdsByFullNameLower.put(acc.getFullName().trim().toLowerCase(Locale.ROOT), acc.getId());
			}
		}

		List<ParsedBankRow> result = new ArrayList<>();
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
			String headerLine = null;
			while ((headerLine = reader.readLine()) != null) {
				if (!headerLine.isBlank()) {
					break;
				}
			}
			if (headerLine == null) {
				return result;
			}
			if (!headerLine.isEmpty() && headerLine.charAt(0) == '\uFEFF') {
				headerLine = headerLine.substring(1);
			}
			char delimiter = detectDelimiter(headerLine);
			List<String> headers = AccountingCsvService.parseCsvLine(headerLine, delimiter);

			int dateIdx = findColumn(headers, List.of("buchungstag", "valutadatum", "buchungsdatum", "date", "datum"));
			int descIdx = findColumn(headers, List.of("beguenstigter", "begünstigter", "zahlungspflichtiger", "empfänger",
					"empfaenger", "payee", "description", "beschreibung", "buchungstext", "vorgang"));
			int memoIdx = findColumn(headers, List.of("verwendungszweck", "memo", "notes", "notiz", "zweck"));
			int amountIdx = findColumn(headers, List.of("betrag", "amount", "umsatz", "value", "wert"));

			if (dateIdx < 0) dateIdx = 0;
			if (descIdx < 0) descIdx = Math.min(1, headers.size() - 1);
			if (amountIdx < 0) amountIdx = headers.size() - 1;

			String line;
			int rowNum = 0;
			while ((line = reader.readLine()) != null) {
				if (line.isBlank()) {
					continue;
				}
				List<String> cols = AccountingCsvService.parseCsvLine(line, delimiter);
				if (cols.size() <= Math.max(dateIdx, amountIdx)) {
					continue;
				}
				LocalDate date = parseDate(cols.get(dateIdx));
				BigDecimal amount = parseAmount(cols.get(amountIdx));
				if (date == null || amount == null || amount.compareTo(BigDecimal.ZERO) == 0) {
					continue;
				}
				String desc = descIdx < cols.size() ? cols.get(descIdx).trim() : "";
				String memo = (memoIdx >= 0 && memoIdx < cols.size() && memoIdx != descIdx) ? cols.get(memoIdx).trim() : null;
				if (desc.isEmpty() && memo != null && !memo.isEmpty()) {
					desc = memo;
					memo = null;
				}
				if (desc.isEmpty()) {
					desc = "Bank Import";
				}
				if (memo != null && memo.isEmpty()) {
					memo = null;
				}

				BigDecimal scaledAmount = amount.setScale(2, RoundingMode.HALF_UP);
				String dupKey = date + "|" + scaledAmount.toPlainString();
				boolean possibleDup = existingKeys.contains(dupKey);
				RuleMatch ruleMatch = bankImportRuleService.matchFirst(
						activeRules, desc, memo, scaledAmount, accountIdsByFullNameLower);
				@Nullable UUID suggestedCounter = ruleMatch != null
						? ruleMatch.accountId()
						: accountingService.suggestCounterAccountId(desc, targetAccountId);
				@Nullable String matchedRuleName = ruleMatch != null ? ruleMatch.ruleName() : null;

				result.add(new ParsedBankRow(rowNum++, date, desc, scaledAmount,
						memo, possibleDup, suggestedCounter, matchedRuleName));
			}
		}
		return result;
	}

	static @Nullable LocalDate parseDate(@Nullable String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String cleaned = raw.trim();
		for (DateTimeFormatter fmt : DATE_FORMATS) {
			try {
				return LocalDate.parse(cleaned, fmt);
			} catch (DateTimeParseException ignored) {
				// try next format
			}
		}
		return null;
	}

	static @Nullable BigDecimal parseAmount(@Nullable String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String cleaned = raw.trim()
				.replace("EUR", "")
				.replace("€", "")
				.replace(" ", "")
				.replace("\u00A0", "");
		if (cleaned.isEmpty()) {
			return null;
		}
		int lastComma = cleaned.lastIndexOf(',');
		int lastDot = cleaned.lastIndexOf('.');
		if (lastComma > lastDot) {
			// German format: 1.234,56 -> 1234.56
			cleaned = cleaned.replace(".", "").replace(',', '.');
		} else if (lastDot > lastComma && lastComma >= 0) {
			// US format: 1,234.56 -> 1234.56
			cleaned = cleaned.replace(",", "");
		}
		try {
			return new BigDecimal(cleaned);
		} catch (NumberFormatException ex) {
			return null;
		}
	}

	private static int findColumn(List<String> headers, List<String> keywords) {
		for (String kw : keywords) {
			for (int i = 0; i < headers.size(); i++) {
				String h = headers.get(i).trim().toLowerCase(Locale.ROOT);
				if (h.equals(kw) || h.contains(kw)) {
					return i;
				}
			}
		}
		return -1;
	}

	private static char detectDelimiter(String headerLine) {
		int commas = 0;
		int semicolons = 0;
		for (int i = 0; i < headerLine.length(); i++) {
			char c = headerLine.charAt(i);
			if (c == ',') commas++;
			else if (c == ';') semicolons++;
		}
		return semicolons >= commas ? ';' : ',';
	}

	private static String csvField(@Nullable String value) {
		if (value == null || value.isEmpty()) {
			return "";
		}
		if (value.indexOf(',') >= 0 || value.indexOf('"') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
			return "\"" + value.replace("\"", "\"\"") + "\"";
		}
		return value;
	}
}
