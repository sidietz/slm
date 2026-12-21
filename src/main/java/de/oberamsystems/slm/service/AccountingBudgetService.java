package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBudget;
import de.oberamsystems.slm.model.AccountingBudgetRepository;

@Service
public class AccountingBudgetService {

	public record BudgetRow(
			UUID id,
			UUID accountId,
			String accountFullName,
			String accountType,
			BigDecimal targetAmount,
			BigDecimal actualAmount,
			BigDecimal remainingAmount,
			int percentUsed,
			boolean overBudget,
			@Nullable String notes) {
	}

	public record BudgetOverview(
			int year,
			@Nullable Integer month,
			LocalDate periodFrom,
			LocalDate periodTo,
			List<BudgetRow> rows,
			BigDecimal totalTarget,
			BigDecimal totalActual,
			BigDecimal totalRemaining,
			int overBudgetCount) {
	}

	private final AccountingBudgetRepository budgetRepo;
	private final AccountingAccountRepository accountRepo;
	private final AccountingService accountingService;
	private final AccountingBookService bookService;

	public AccountingBudgetService(
			AccountingBudgetRepository budgetRepo,
			AccountingAccountRepository accountRepo,
			AccountingService accountingService,
			AccountingBookService bookService) {
		this.budgetRepo = budgetRepo;
		this.accountRepo = accountRepo;
		this.accountingService = accountingService;
		this.bookService = bookService;
	}

	@Transactional
	public AccountingBudget setBudget(
			UUID accountId,
			int year,
			@Nullable Integer month,
			BigDecimal targetAmount,
			@Nullable String notes) {

		if (year < 2000 || year > 2100) {
			throw new IllegalArgumentException("Budget year must be between 2000 and 2100.");
		}
		if (month != null && (month < 1 || month > 12)) {
			throw new IllegalArgumentException("Budget month must be between 1 and 12 (or null for yearly).");
		}
		if (targetAmount == null || targetAmount.compareTo(BigDecimal.ZERO) < 0) {
			throw new IllegalArgumentException("Target budget amount must be >= 0.00.");
		}

		AccountingAccount account = accountRepo.findById(accountId)
				.orElseThrow(() -> new IllegalArgumentException("Account not found: " + accountId));
		bookService.assertOpen(account.getBook());

		Optional<AccountingBudget> existing = (month == null)
				? budgetRepo.findByAccountIdAndBudgetYearAndBudgetMonthIsNull(accountId, year)
				: budgetRepo.findByAccountIdAndBudgetYearAndBudgetMonth(accountId, year, month);

		AccountingBudget budget = existing.orElseGet(AccountingBudget::new);
		budget.setAccount(account);
		budget.setBudgetYear(year);
		budget.setBudgetMonth(month);
		budget.setTargetAmount(targetAmount.setScale(2, RoundingMode.HALF_UP));
		budget.setNotes(notes != null && !notes.isBlank() ? notes.trim() : null);
		return budgetRepo.save(budget);
	}

	@Transactional
	public void deleteBudget(UUID budgetId) {
		if (!budgetRepo.existsById(budgetId)) {
			throw new IllegalArgumentException("Budget not found: " + budgetId);
		}
		budgetRepo.deleteById(budgetId);
	}

	public BudgetOverview getBudgetOverview(int year, @Nullable Integer month) {
		return getBudgetOverview(Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId()), year, month);
	}

	public BudgetOverview getBudgetOverview(UUID bookId, int year, @Nullable Integer month) {
		LocalDate from;
		LocalDate to;
		List<AccountingBudget> budgets;
		if (month != null) {
			YearMonth ym = YearMonth.of(year, month);
			from = ym.atDay(1);
			to = ym.atEndOfMonth();
			budgets = budgetRepo.findByAccountBookIdAndBudgetYearAndBudgetMonthOrderByAccountFullNameAsc(bookId, year, month);
		} else {
			from = LocalDate.of(year, 1, 1);
			to = LocalDate.of(year, 12, 31);
			budgets = budgetRepo.findByAccountBookIdAndBudgetYearAndBudgetMonthIsNullOrderByAccountFullNameAsc(bookId, year);
		}

		Map<UUID, BigDecimal> rawBalances = accountingService.getRawBalancesByAccountForBookBetween(bookId, from, to);
		List<AccountingAccount> allAccounts = accountRepo.findByBookIdOrderByFullNameAsc(bookId);

		List<BudgetRow> rows = new ArrayList<>(budgets.size());
		BigDecimal totalTarget = BigDecimal.ZERO;
		BigDecimal totalActual = BigDecimal.ZERO;
		int overBudgetCount = 0;

		for (AccountingBudget b : budgets) {
			AccountingAccount acc = b.getAccount();
			UUID accId = Objects.requireNonNull(acc.getId());
			// Roll up descendant accounts if a parent/category account is budgeted
			String prefix = acc.getFullName() + ":";
			BigDecimal rawSum = rawBalances.getOrDefault(accId, BigDecimal.ZERO);
			for (AccountingAccount candidate : allAccounts) {
				if (candidate.getId() != null && candidate.getFullName().startsWith(prefix)) {
					rawSum = rawSum.add(rawBalances.getOrDefault(candidate.getId(), BigDecimal.ZERO));
				}
			}

			BigDecimal actual = AccountingService.toDisplayBalance(acc.getAccountType(), rawSum);
			BigDecimal target = b.getTargetAmount().setScale(2, RoundingMode.HALF_UP);
			BigDecimal remaining = target.subtract(actual).setScale(2, RoundingMode.HALF_UP);

			int pct = 0;
			if (target.compareTo(BigDecimal.ZERO) > 0) {
				pct = actual.multiply(new BigDecimal("100"))
						.divide(target, 0, RoundingMode.HALF_UP)
						.intValue();
			} else if (actual.compareTo(BigDecimal.ZERO) > 0) {
				pct = 100;
			}
			boolean over = actual.compareTo(target) > 0;
			if (over) {
				overBudgetCount++;
			}

			totalTarget = totalTarget.add(target);
			totalActual = totalActual.add(actual);

			rows.add(new BudgetRow(
					Objects.requireNonNull(b.getId()),
					accId,
					acc.getFullName(),
					acc.getAccountType().name(),
					target,
					actual,
					remaining,
					Math.max(0, pct),
					over,
					b.getNotes()));
		}

		return new BudgetOverview(
				year,
				month,
				from,
				to,
				rows,
				totalTarget.setScale(2, RoundingMode.HALF_UP),
				totalActual.setScale(2, RoundingMode.HALF_UP),
				totalTarget.subtract(totalActual).setScale(2, RoundingMode.HALF_UP),
				overBudgetCount);
	}

	@Transactional
	public int copyFromPreviousMonth(int targetYear, int targetMonth) {
		YearMonth targetYm = YearMonth.of(targetYear, targetMonth);
		YearMonth prevYm = targetYm.minusMonths(1);
		List<AccountingBudget> prevBudgets = budgetRepo
				.findByBudgetYearAndBudgetMonthOrderByAccountFullNameAsc(prevYm.getYear(), prevYm.getMonthValue());

		int copied = 0;
		for (AccountingBudget prev : prevBudgets) {
			UUID accId = Objects.requireNonNull(prev.getAccount().getId());
			if (budgetRepo.findByAccountIdAndBudgetYearAndBudgetMonth(accId, targetYear, targetMonth).isEmpty()) {
				setBudget(accId, targetYear, targetMonth, prev.getTargetAmount(), prev.getNotes());
				copied++;
			}
		}
		return copied;
	}
}
