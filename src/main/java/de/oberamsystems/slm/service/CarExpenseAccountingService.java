package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingSplitRepository;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.Car;
import de.oberamsystems.slm.model.CarExpense;
import de.oberamsystems.slm.model.CarExpenseAccountMapping;
import de.oberamsystems.slm.model.CarExpenseAccountMappingRepository;
import de.oberamsystems.slm.model.CarExpenseRepository;
import de.oberamsystems.slm.model.CarExpenseType;
import de.oberamsystems.slm.model.CarRepository;
import de.oberamsystems.slm.service.AccountingService.SplitInput;

@Service
public class CarExpenseAccountingService {

	public static final String DEFAULT_FALLBACK_PAYMENT_ACCOUNT = "Aktiva:Barvermögen:Girokonto";

	public record UnlinkedCarSplit(
			UUID splitId,
			UUID transactionId,
			LocalDate entryDate,
			int fiscalYear,
			String description,
			@Nullable String memo,
			String accountFullName,
			BigDecimal amount,
			CarExpenseType suggestedExpenseType) {
	}

	private final CarExpenseAccountMappingRepository mappingRepo;
	private final CarExpenseRepository carExpenseRepo;
	private final CarRepository carRepo;
	private final AccountingBookService bookService;
	private final AccountingAccountRepository accountRepo;
	private final AccountingSplitRepository splitRepo;
	private final AccountingService accountingService;

	public CarExpenseAccountingService(
			CarExpenseAccountMappingRepository mappingRepo,
			CarExpenseRepository carExpenseRepo,
			CarRepository carRepo,
			AccountingBookService bookService,
			AccountingAccountRepository accountRepo,
			AccountingSplitRepository splitRepo,
			AccountingService accountingService) {
		this.mappingRepo = mappingRepo;
		this.carExpenseRepo = carExpenseRepo;
		this.carRepo = carRepo;
		this.bookService = bookService;
		this.accountRepo = accountRepo;
		this.splitRepo = splitRepo;
		this.accountingService = accountingService;
	}

	public Map<CarExpenseType, CarExpenseAccountMapping> getMappingsMap() {
		Map<CarExpenseType, CarExpenseAccountMapping> map = new EnumMap<>(CarExpenseType.class);
		for (CarExpenseAccountMapping m : mappingRepo.findAll()) {
			map.put(m.getExpenseType(), m);
		}
		return map;
	}

	@Transactional
	public @Nullable CarExpenseAccountMapping saveMapping(
			CarExpenseType type,
			@Nullable String accountFullName,
			@Nullable String defaultPaymentAccountFullName) {
		if (accountFullName == null || accountFullName.isBlank()) {
			if (mappingRepo.existsById(type)) {
				mappingRepo.deleteById(type);
			}
			return null;
		}
		String cleanAcc = accountFullName.trim();
		String cleanPay = (defaultPaymentAccountFullName != null && !defaultPaymentAccountFullName.isBlank())
				? defaultPaymentAccountFullName.trim()
				: null;
		CarExpenseAccountMapping mapping = mappingRepo.findById(type)
				.orElseGet(() -> new CarExpenseAccountMapping(type, cleanAcc, cleanPay));
		mapping.setAccountFullName(cleanAcc);
		mapping.setDefaultPaymentAccountFullName(cleanPay);
		return mappingRepo.save(mapping);
	}

	public List<AccountingAccount> listPostableExpenseAccountsInActiveBook() {
		UUID bookId = Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId());
		return accountRepo.findByBookIdAndPlaceholderFalseOrderByFullNameAsc(bookId).stream()
				.filter(a -> a.getAccountType() == AccountType.EXPENSE)
				.sorted(Comparator.comparing(AccountingAccount::getFullName, String.CASE_INSENSITIVE_ORDER))
				.toList();
	}

	public List<AccountingAccount> listPostablePaymentAccountsInActiveBook() {
		UUID bookId = Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId());
		return accountRepo.findByBookIdAndPlaceholderFalseOrderByFullNameAsc(bookId).stream()
				.filter(a -> a.getAccountType() == AccountType.ASSET
						|| a.getAccountType() == AccountType.BANK
						|| a.getAccountType() == AccountType.CASH
						|| a.getAccountType() == AccountType.CREDIT
						|| a.getAccountType() == AccountType.LIABILITY)
				.sorted(Comparator.comparing(AccountingAccount::getFullName, String.CASE_INSENSITIVE_ORDER))
				.toList();
	}

	@Transactional
	public AccountingTransaction bookExpenseInAccounting(
			CarExpense expense,
			@Nullable UUID paymentAccountId,
			@Nullable String paymentAccountFullNameOverride) {

		if (expense.getAccountingTransaction() != null) {
			throw new IllegalStateException("Car expense is already linked to an accounting transaction.");
		}
		CarExpenseAccountMapping mapping = mappingRepo.findById(expense.getExpenseType())
				.orElseThrow(() -> new IllegalStateException(
						"No accounting account mapped for category '" + expense.getExpenseType().getDisplayName()
								+ "'. Configure it under Account Mapping first."));

		int targetYear = expense.getExpenseDate().getYear();
		AccountingBook book = bookService.resolveBook(targetYear);
		bookService.assertOpen(book);
		UUID bookId = Objects.requireNonNull(book.getId());

		AccountingAccount expenseAccount = accountRepo
				.findByBookIdAndFullNameIgnoreCase(bookId, mapping.getAccountFullName())
				.orElseThrow(() -> new IllegalStateException(
						"Mapped account '" + mapping.getAccountFullName()
								+ "' does not exist in fiscal year " + targetYear
								+ ". Create it in /accounting or update the mapping."));
		if (expenseAccount.isPlaceholder()) {
			throw new IllegalStateException("Mapped account '" + expenseAccount.getFullName() + "' is a placeholder.");
		}

		AccountingAccount paymentAccount = resolvePaymentAccount(
				bookId, targetYear, paymentAccountId, paymentAccountFullNameOverride,
				mapping.getDefaultPaymentAccountFullName());

		BigDecimal absAmount = expense.getAmount().abs().setScale(2, RoundingMode.HALF_UP);
		if (absAmount.compareTo(BigDecimal.ZERO) <= 0) {
			throw new IllegalArgumentException("Expense amount must be positive.");
		}

		// Standard expense: Debit EXPENSE (+), Credit Payment (-).
		// Credit (REFUND / GHG_QUOTA): Credit EXPENSE (-), Debit Payment (+).
		BigDecimal expenseSplitAmount = expense.isCredit() ? absAmount.negate() : absAmount;
		BigDecimal paymentSplitAmount = expenseSplitAmount.negate();

		String carPrefix = (expense.getCar() != null && expense.getCar().getName() != null)
				? "[" + expense.getCar().getName() + "] "
				: "";
		String description = carPrefix + expense.getTitle();
		String memo = expense.getNote();

		AccountingTransaction tx = accountingService.recordTransaction(
				expense.getExpenseDate(),
				description,
				null,
				memo,
				List.of(
						new SplitInput(Objects.requireNonNull(expenseAccount.getId()), expenseSplitAmount, memo),
						new SplitInput(Objects.requireNonNull(paymentAccount.getId()), paymentSplitAmount, null)));

		expense.setAccountingTransaction(tx);
		carExpenseRepo.save(expense);
		return tx;
	}

	private AccountingAccount resolvePaymentAccount(
			UUID bookId,
			int targetYear,
			@Nullable UUID paymentAccountId,
			@Nullable String paymentAccountFullNameOverride,
			@Nullable String mappingDefaultPaymentFullName) {

		if (paymentAccountId != null) {
			AccountingAccount selected = accountRepo.findById(paymentAccountId)
					.orElseThrow(() -> new IllegalArgumentException("Payment account not found: " + paymentAccountId));
			if (bookId.equals(selected.getBook().getId())) {
				return selected;
			}
			// Selected payment account came from another fiscal year dropdown -> resolve by fullName in targetYear
			return accountRepo.findByBookIdAndFullNameIgnoreCase(bookId, selected.getFullName())
					.orElseThrow(() -> new IllegalStateException(
							"Payment account '" + selected.getFullName() + "' does not exist in fiscal year " + targetYear + "."));
		}
		if (paymentAccountFullNameOverride != null && !paymentAccountFullNameOverride.isBlank()) {
			return accountRepo.findByBookIdAndFullNameIgnoreCase(bookId, paymentAccountFullNameOverride.trim())
					.orElseThrow(() -> new IllegalStateException(
							"Payment account '" + paymentAccountFullNameOverride + "' not found in fiscal year " + targetYear + "."));
		}
		if (mappingDefaultPaymentFullName != null && !mappingDefaultPaymentFullName.isBlank()) {
			var found = accountRepo.findByBookIdAndFullNameIgnoreCase(bookId, mappingDefaultPaymentFullName.trim());
			if (found.isPresent()) {
				return found.get();
			}
		}
		var defaultGiro = accountRepo.findByBookIdAndFullNameIgnoreCase(bookId, DEFAULT_FALLBACK_PAYMENT_ACCOUNT);
		if (defaultGiro.isPresent()) {
			return defaultGiro.get();
		}
		return accountRepo.findByBookIdAndPlaceholderFalseOrderByFullNameAsc(bookId).stream()
				.filter(a -> a.getAccountType() == AccountType.BANK
						|| a.getAccountType() == AccountType.ASSET
						|| a.getAccountType() == AccountType.CASH)
				.findFirst()
				.orElseThrow(() -> new IllegalStateException(
						"No payment account found in fiscal year " + targetYear + ". Please select one explicitly."));
	}

	public List<UnlinkedCarSplit> findUnlinkedAccountingSplits(@Nullable Integer fiscalYear) {
		List<CarExpenseAccountMapping> mappings = mappingRepo.findAll();
		if (mappings.isEmpty()) {
			return List.of();
		}

		// Map lower(fullName) -> primary suggested CarExpenseType (prefer deterministic enum name order)
		Map<String, CarExpenseType> suggestedTypeByFullName = new HashMap<>();
		mappings.stream()
				.sorted(Comparator.comparing(m -> m.getExpenseType().name()))
				.forEach(m -> suggestedTypeByFullName.putIfAbsent(
						m.getAccountFullName().trim().toLowerCase(Locale.ROOT),
						m.getExpenseType()));

		Set<UUID> linkedTxIds = carExpenseRepo.findLinkedAccountingTransactionIds();
		List<AccountingSplit> splits = splitRepo.findSplitsByAccountFullNamesLower(suggestedTypeByFullName.keySet());

		List<UnlinkedCarSplit> result = new ArrayList<>();
		for (AccountingSplit s : splits) {
			AccountingTransaction tx = Objects.requireNonNull(s.getTransaction());
			UUID txId = Objects.requireNonNull(tx.getId());
			if (linkedTxIds.contains(txId)) {
				continue;
			}
			int year = tx.getBook().getFiscalYear();
			if (fiscalYear != null && year != fiscalYear) {
				continue;
			}
			String lowerFullName = s.getAccount().getFullName().toLowerCase(Locale.ROOT);
			CarExpenseType suggested = s.getAmount().compareTo(BigDecimal.ZERO) < 0
					? CarExpenseType.REFUND
					: suggestedTypeByFullName.getOrDefault(lowerFullName, CarExpenseType.OTHER);

			result.add(new UnlinkedCarSplit(
					Objects.requireNonNull(s.getId()),
					txId,
					tx.getEntryDate(),
					year,
					tx.getDescription(),
					s.getMemo(),
					s.getAccount().getFullName(),
					s.getAmount(),
					suggested));
		}
		return result;
	}

	@Transactional
	public CarExpense importAccountingSplitAsCarExpense(
			UUID splitId,
			Long carId,
			CarExpenseType expenseType,
			@Nullable BigDecimal odometer) {

		AccountingSplit split = splitRepo.findById(splitId)
				.orElseThrow(() -> new IllegalArgumentException("Accounting split not found: " + splitId));
		AccountingTransaction tx = Objects.requireNonNull(split.getTransaction());
		UUID txId = Objects.requireNonNull(tx.getId());
		if (carExpenseRepo.existsByAccountingTransactionId(txId)) {
			throw new IllegalStateException("This accounting transaction is already linked to a car expense.");
		}
		Car car = carRepo.findById(carId)
				.orElseThrow(() -> new IllegalArgumentException("Vehicle not found: " + carId));

		BigDecimal absAmount = split.getAmount().abs().setScale(2, RoundingMode.HALF_UP);
		String title = (tx.getDescription() != null && !tx.getDescription().isBlank())
				? tx.getDescription().trim()
				: expenseType.getDisplayName();

		CarExpense expense = new CarExpense(
				car,
				expenseType,
				tx.getEntryDate(),
				odometer,
				absAmount,
				title,
				split.getMemo());
		expense.setAccountingTransaction(tx);
		return carExpenseRepo.save(expense);
	}
}
