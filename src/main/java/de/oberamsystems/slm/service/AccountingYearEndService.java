package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.service.AccountingService.SplitInput;

@Service
public class AccountingYearEndService {

	public record ClosingLine(
			UUID accountId,
			String accountFullName,
			AccountType accountType,
			BigDecimal periodBalance,
			BigDecimal closingSplitAmount) {
	}

	public record YearEndPreview(
			int year,
			LocalDate closingDate,
			List<ClosingLine> incomeLines,
			List<ClosingLine> expenseLines,
			BigDecimal totalIncome,
			BigDecimal totalExpense,
			BigDecimal netResult) {
	}

	private final AccountingAccountRepository accountRepo;
	private final AccountingService accountingService;
	private final AccountingBookService bookService;

	public AccountingYearEndService(
			AccountingAccountRepository accountRepo,
			AccountingService accountingService,
			AccountingBookService bookService) {
		this.accountRepo = accountRepo;
		this.accountingService = accountingService;
		this.bookService = bookService;
	}

	public YearEndPreview previewClosing(int year) {
		return previewClosing(Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId()), year);
	}

	public YearEndPreview previewClosing(UUID bookId, int year) {
		LocalDate from = LocalDate.of(year, 1, 1);
		LocalDate to = LocalDate.of(year, 12, 31);
		Map<UUID, BigDecimal> rawBalances = accountingService.getRawBalancesByAccountForBookBetween(bookId, from, to);

		List<ClosingLine> incomeLines = new ArrayList<>();
		List<ClosingLine> expenseLines = new ArrayList<>();
		BigDecimal totalIncome = BigDecimal.ZERO;
		BigDecimal totalExpense = BigDecimal.ZERO;

		List<AccountingAccount> accounts = accountRepo.findByBookIdAndPlaceholderFalseOrderByFullNameAsc(bookId);
		for (AccountingAccount acc : accounts) {
			if (acc.getAccountType() != AccountType.INCOME && acc.getAccountType() != AccountType.EXPENSE) {
				continue;
			}
			UUID id = Objects.requireNonNull(acc.getId());
			BigDecimal raw = rawBalances.getOrDefault(id, BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
			if (raw.compareTo(BigDecimal.ZERO) == 0) {
				continue;
			}
			BigDecimal display = AccountingService.toDisplayBalance(acc.getAccountType(), raw);
			// To zero out an account whose raw sum is `raw`, the closing split must be `-raw`.
			BigDecimal closingSplit = raw.negate().setScale(2, RoundingMode.HALF_UP);
			ClosingLine line = new ClosingLine(id, acc.getFullName(), acc.getAccountType(), display, closingSplit);

			if (acc.getAccountType() == AccountType.INCOME) {
				incomeLines.add(line);
				totalIncome = totalIncome.add(display);
			} else {
				expenseLines.add(line);
				totalExpense = totalExpense.add(display);
			}
		}

		incomeLines.sort(Comparator.comparing(ClosingLine::accountFullName, String.CASE_INSENSITIVE_ORDER));
		expenseLines.sort(Comparator.comparing(ClosingLine::accountFullName, String.CASE_INSENSITIVE_ORDER));

		BigDecimal netResult = totalIncome.subtract(totalExpense).setScale(2, RoundingMode.HALF_UP);
		return new YearEndPreview(
				year,
				to,
				incomeLines,
				expenseLines,
				totalIncome.setScale(2, RoundingMode.HALF_UP),
				totalExpense.setScale(2, RoundingMode.HALF_UP),
				netResult);
	}

	@Transactional
	public AccountingTransaction executeClosing(int year, UUID equityAccountId) {
		AccountingAccount equityAccount = accountRepo.findById(equityAccountId)
				.orElseThrow(() -> new IllegalArgumentException("Equity account not found: " + equityAccountId));
		if (equityAccount.getAccountType() != AccountType.EQUITY) {
			throw new IllegalArgumentException(
					"Target closing account must be of type EQUITY (got " + equityAccount.getAccountType() + ").");
		}
		if (equityAccount.isPlaceholder()) {
			throw new IllegalArgumentException("Cannot post year-end closing entry to a placeholder account.");
		}
		bookService.assertOpen(equityAccount.getBook());

		YearEndPreview preview = previewClosing(Objects.requireNonNull(equityAccount.getBook().getId()), year);
		if (preview.incomeLines().isEmpty() && preview.expenseLines().isEmpty()) {
			throw new IllegalStateException(
					"No non-zero income or expense accounts found for fiscal year " + year + ".");
		}

		List<SplitInput> splits = new ArrayList<>();
		BigDecimal runningSum = BigDecimal.ZERO;

		for (ClosingLine line : preview.incomeLines()) {
			splits.add(new SplitInput(line.accountId(), line.closingSplitAmount(), "Year-end close " + year));
			runningSum = runningSum.add(line.closingSplitAmount());
		}
		for (ClosingLine line : preview.expenseLines()) {
			splits.add(new SplitInput(line.accountId(), line.closingSplitAmount(), "Year-end close " + year));
			runningSum = runningSum.add(line.closingSplitAmount());
		}

		BigDecimal equitySplit = runningSum.negate().setScale(2, RoundingMode.HALF_UP);
		if (equitySplit.compareTo(BigDecimal.ZERO) != 0) {
			splits.add(new SplitInput(equityAccountId, equitySplit, "Net result " + year));
		}

		return accountingService.recordTransaction(
				LocalDate.of(year, 12, 31),
				"Year-End Closing " + year,
				"CLOSE-" + year,
				"Automatic fiscal year-end closing entry transferring net result ("
						+ preview.netResult().toPlainString() + " EUR) to " + equityAccount.getFullName(),
				splits);
	}
}
