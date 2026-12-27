package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingSplitRepository;

@Service
public class AccountingReportService {

	private static final DateTimeFormatter MONTH_LABEL_FMT = DateTimeFormatter.ofPattern("MMM yy", Locale.ENGLISH);

	public record DateWindow(String periodKey, LocalDate from, LocalDate to, String label) {
	}

	public record AccountAmountRow(UUID accountId, String fullName, String name, AccountType accountType, BigDecimal amount) {
	}

	public record CategoryShare(String category, BigDecimal amount, double sharePercent) {
	}

	public record MonthlyPoint(String monthLabel, BigDecimal income, BigDecimal expense, BigDecimal netWorth) {
	}

	public record FinancialReport(
			DateWindow window,
			List<AccountAmountRow> assetRows,
			List<AccountAmountRow> liabilityRows,
			BigDecimal totalAssets,
			BigDecimal totalLiabilities,
			BigDecimal netWorth,
			List<AccountAmountRow> incomeRows,
			List<AccountAmountRow> expenseRows,
			BigDecimal totalIncome,
			BigDecimal totalExpense,
			BigDecimal netSavings,
			BigDecimal savingsRatePercent,
			List<CategoryShare> expenseBreakdown,
			List<MonthlyPoint> monthlyTrend) {
	}

	private final AccountingAccountRepository accountRepo;
	private final AccountingSplitRepository splitRepo;
	private final AccountingBookService bookService;

	public AccountingReportService(
			AccountingAccountRepository accountRepo,
			AccountingSplitRepository splitRepo,
			AccountingBookService bookService) {
		this.accountRepo = accountRepo;
		this.splitRepo = splitRepo;
		this.bookService = bookService;
	}

	public DateWindow resolveWindow(@Nullable String periodKey, @Nullable LocalDate customFrom, @Nullable LocalDate customTo) {
		LocalDate today = LocalDate.now(TimeZoneConfig.getZoneId());
		String key = (periodKey == null || periodKey.isBlank()) ? "MTD" : periodKey.trim().toUpperCase(Locale.ROOT);

		return switch (key) {
			case "LAST_MONTH" -> {
				YearMonth prev = YearMonth.from(today).minusMonths(1);
				yield new DateWindow("LAST_MONTH", prev.atDay(1), prev.atEndOfMonth(), "Last Month (" + prev + ")");
			}
			case "QUARTER" -> {
				int qStartMonth = ((today.getMonthValue() - 1) / 3) * 3 + 1;
				LocalDate qStart = LocalDate.of(today.getYear(), qStartMonth, 1);
				yield new DateWindow("QUARTER", qStart, today, "Quarter to Date");
			}
			case "YTD" -> new DateWindow("YTD", LocalDate.of(today.getYear(), 1, 1), today, "Year to Date (" + today.getYear() + ")");
			case "LAST_YEAR" -> {
				int y = today.getYear() - 1;
				yield new DateWindow("LAST_YEAR", LocalDate.of(y, 1, 1), LocalDate.of(y, 12, 31), "Last Year (" + y + ")");
			}
			case "ALL" -> new DateWindow("ALL", LocalDate.of(1970, 1, 1), today, "All Time");
			case "CUSTOM" -> {
				LocalDate from = customFrom != null ? customFrom : today.withDayOfMonth(1);
				LocalDate to = customTo != null ? customTo : today;
				if (from.isAfter(to)) {
					LocalDate tmp = from;
					from = to;
					to = tmp;
				}
				yield new DateWindow("CUSTOM", from, to, from + " to " + to);
			}
			default -> new DateWindow("MTD", today.withDayOfMonth(1), today, "Month to Date");
		};
	}

	public FinancialReport buildReport(DateWindow window) {
		return buildReport(Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId()), window);
	}

	public FinancialReport buildReport(UUID bookId, DateWindow window) {
		List<AccountingAccount> accounts = accountRepo.findByBookIdOrderByFullNameAsc(bookId);
		Map<UUID, BigDecimal> asOfRaw = toMap(splitRepo.sumAmountsByAccountForBookUpTo(bookId, window.to()));
		Map<UUID, BigDecimal> periodRaw = toMap(splitRepo.sumAmountsByAccountForBookBetween(bookId, window.from(), window.to()));

		List<AccountAmountRow> assetRows = new ArrayList<>();
		List<AccountAmountRow> liabilityRows = new ArrayList<>();
		List<AccountAmountRow> incomeRows = new ArrayList<>();
		List<AccountAmountRow> expenseRows = new ArrayList<>();

		BigDecimal totalAssets = BigDecimal.ZERO;
		BigDecimal totalLiabilities = BigDecimal.ZERO;
		BigDecimal totalIncome = BigDecimal.ZERO;
		BigDecimal totalExpense = BigDecimal.ZERO;

		Map<String, BigDecimal> expenseByCategory = new HashMap<>();

		for (AccountingAccount a : accounts) {
			UUID id = a.getId();
			if (id == null || a.isPlaceholder()) {
				continue;
			}
			BigDecimal rawAsOf = asOfRaw.getOrDefault(id, BigDecimal.ZERO);
			BigDecimal dispAsOf = AccountingService.toDisplayBalance(a.getAccountType(), rawAsOf);
			if (a.getAccountType().isAssetCategory() && dispAsOf.compareTo(BigDecimal.ZERO) != 0) {
				assetRows.add(new AccountAmountRow(id, a.getFullName(), a.getName(), a.getAccountType(), dispAsOf));
				totalAssets = totalAssets.add(dispAsOf);
			} else if (a.getAccountType().isLiabilityCategory() && dispAsOf.compareTo(BigDecimal.ZERO) != 0) {
				liabilityRows.add(new AccountAmountRow(id, a.getFullName(), a.getName(), a.getAccountType(), dispAsOf));
				totalLiabilities = totalLiabilities.add(dispAsOf);
			}

			BigDecimal rawPeriod = periodRaw.getOrDefault(id, BigDecimal.ZERO);
			BigDecimal dispPeriod = AccountingService.toDisplayBalance(a.getAccountType(), rawPeriod);
			if (a.getAccountType() == AccountType.INCOME && dispPeriod.compareTo(BigDecimal.ZERO) != 0) {
				incomeRows.add(new AccountAmountRow(id, a.getFullName(), a.getName(), a.getAccountType(), dispPeriod));
				totalIncome = totalIncome.add(dispPeriod);
			} else if (a.getAccountType() == AccountType.EXPENSE && dispPeriod.compareTo(BigDecimal.ZERO) != 0) {
				expenseRows.add(new AccountAmountRow(id, a.getFullName(), a.getName(), a.getAccountType(), dispPeriod));
				totalExpense = totalExpense.add(dispPeriod);
				String topCategory = extractTopExpenseCategory(a.getFullName());
				expenseByCategory.merge(topCategory, dispPeriod, BigDecimal::add);
			}
		}

		Comparator<AccountAmountRow> byAmountDesc = Comparator.comparing(AccountAmountRow::amount).reversed();
		assetRows.sort(byAmountDesc);
		liabilityRows.sort(byAmountDesc);
		incomeRows.sort(byAmountDesc);
		expenseRows.sort(byAmountDesc);

		BigDecimal netWorth = totalAssets.subtract(totalLiabilities).setScale(2, RoundingMode.HALF_UP);
		BigDecimal netSavings = totalIncome.subtract(totalExpense).setScale(2, RoundingMode.HALF_UP);
		BigDecimal savingsRate = BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
		if (totalIncome.compareTo(BigDecimal.ZERO) > 0) {
			savingsRate = netSavings.multiply(new BigDecimal("100"))
					.divide(totalIncome, 1, RoundingMode.HALF_UP);
		}

		final BigDecimal expTotalForShare = totalExpense;
		List<CategoryShare> expenseBreakdown = expenseByCategory.entrySet().stream()
				.filter(e -> e.getValue().compareTo(BigDecimal.ZERO) > 0)
				.sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed())
				.map(e -> {
					double share = expTotalForShare.compareTo(BigDecimal.ZERO) > 0
							? e.getValue().multiply(new BigDecimal("100"))
									.divide(expTotalForShare, 1, RoundingMode.HALF_UP).doubleValue()
							: 0.0;
					return new CategoryShare(e.getKey(), e.getValue().setScale(2, RoundingMode.HALF_UP), share);
				})
				.toList();

		List<MonthlyPoint> trend = buildTrailing12MonthsTrend(bookId, accounts, window.to());

		return new FinancialReport(
				window,
				assetRows,
				liabilityRows,
				totalAssets.setScale(2, RoundingMode.HALF_UP),
				totalLiabilities.setScale(2, RoundingMode.HALF_UP),
				netWorth,
				incomeRows,
				expenseRows,
				totalIncome.setScale(2, RoundingMode.HALF_UP),
				totalExpense.setScale(2, RoundingMode.HALF_UP),
				netSavings,
				savingsRate,
				expenseBreakdown,
				trend);
	}

	private List<MonthlyPoint> buildTrailing12MonthsTrend(UUID bookId, List<AccountingAccount> accounts, LocalDate anchorDate) {
		YearMonth endYm = YearMonth.from(anchorDate);
		List<MonthlyPoint> points = new ArrayList<>(12);

		for (int offset = 11; offset >= 0; offset--) {
			YearMonth ym = endYm.minusMonths(offset);
			LocalDate start = ym.atDay(1);
			LocalDate end = ym.atEndOfMonth();

			Map<UUID, BigDecimal> mRaw = toMap(splitRepo.sumAmountsByAccountForBookBetween(bookId, start, end));
			Map<UUID, BigDecimal> cumRaw = toMap(splitRepo.sumAmountsByAccountForBookUpTo(bookId, end));

			BigDecimal inc = BigDecimal.ZERO;
			BigDecimal exp = BigDecimal.ZERO;
			BigDecimal assets = BigDecimal.ZERO;
			BigDecimal liab = BigDecimal.ZERO;

			for (AccountingAccount a : accounts) {
				UUID id = a.getId();
				if (id == null || a.isPlaceholder()) {
					continue;
				}
				if (a.getAccountType() == AccountType.INCOME) {
					inc = inc.add(AccountingService.toDisplayBalance(a.getAccountType(), mRaw.getOrDefault(id, BigDecimal.ZERO)));
				} else if (a.getAccountType() == AccountType.EXPENSE) {
					exp = exp.add(AccountingService.toDisplayBalance(a.getAccountType(), mRaw.getOrDefault(id, BigDecimal.ZERO)));
				} else if (a.getAccountType().isAssetCategory()) {
					assets = assets.add(AccountingService.toDisplayBalance(a.getAccountType(), cumRaw.getOrDefault(id, BigDecimal.ZERO)));
				} else if (a.getAccountType().isLiabilityCategory()) {
					liab = liab.add(AccountingService.toDisplayBalance(a.getAccountType(), cumRaw.getOrDefault(id, BigDecimal.ZERO)));
				}
			}

			points.add(new MonthlyPoint(
					ym.format(MONTH_LABEL_FMT),
					inc.setScale(2, RoundingMode.HALF_UP),
					exp.setScale(2, RoundingMode.HALF_UP),
					assets.subtract(liab).setScale(2, RoundingMode.HALF_UP)));
		}
		return points;
	}

	private static String extractTopExpenseCategory(String fullName) {
		String[] parts = fullName.split(":", -1);
		if (parts.length >= 2) {
			return parts[1];
		}
		return fullName;
	}

	private static Map<UUID, BigDecimal> toMap(List<Object[]> rows) {
		Map<UUID, BigDecimal> map = new HashMap<>();
		for (Object[] r : rows) {
			UUID id = (UUID) r[0];
			BigDecimal val = r[1] instanceof BigDecimal bd ? bd : new BigDecimal(r[1].toString());
			map.put(id, val.setScale(2, RoundingMode.HALF_UP));
		}
		return map;
	}
}
