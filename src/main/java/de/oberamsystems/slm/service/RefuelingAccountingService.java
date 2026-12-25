package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingSplitRepository;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.Car;
import de.oberamsystems.slm.model.CarRepository;
import de.oberamsystems.slm.model.FuelType;
import de.oberamsystems.slm.model.FuelingType;
import de.oberamsystems.slm.model.Refueling;
import de.oberamsystems.slm.model.RefuelingAccountMapping;
import de.oberamsystems.slm.model.RefuelingAccountMappingRepository;
import de.oberamsystems.slm.model.RefuelingRepository;
import de.oberamsystems.slm.service.AccountingService.SplitInput;

@Service
public class RefuelingAccountingService {

	public static final String DEFAULT_FUEL_ACCOUNT = "Aufwendungen:Fahrtkosten:Auto:Benzin";
	public static final String DEFAULT_FALLBACK_PAYMENT_ACCOUNT = "Aktiva:Barvermögen:Girokonto";

	public record UnlinkedFuelSplit(
			UUID splitId,
			UUID transactionId,
			LocalDate entryDate,
			int fiscalYear,
			String description,
			@Nullable String memo,
			String accountFullName,
			BigDecimal amount,
			@Nullable FuelType suggestedFuelType) {
	}

	private final RefuelingAccountMappingRepository mappingRepo;
	private final RefuelingRepository refuelingRepo;
	private final CarRepository carRepo;
	private final AccountingBookService bookService;
	private final AccountingAccountRepository accountRepo;
	private final AccountingSplitRepository splitRepo;
	private final AccountingService accountingService;

	public RefuelingAccountingService(
			RefuelingAccountMappingRepository mappingRepo,
			RefuelingRepository refuelingRepo,
			CarRepository carRepo,
			AccountingBookService bookService,
			AccountingAccountRepository accountRepo,
			AccountingSplitRepository splitRepo,
			AccountingService accountingService) {
		this.mappingRepo = mappingRepo;
		this.refuelingRepo = refuelingRepo;
		this.carRepo = carRepo;
		this.bookService = bookService;
		this.accountRepo = accountRepo;
		this.splitRepo = splitRepo;
		this.accountingService = accountingService;
	}

	public Map<String, RefuelingAccountMapping> getMappingsMap() {
		Map<String, RefuelingAccountMapping> map = new LinkedHashMap<>();
		mappingRepo.findAll().stream()
				.sorted(Comparator.comparing((RefuelingAccountMapping m) -> !RefuelingAccountMapping.DEFAULT_KEY.equals(m.getMappingKey()))
						.thenComparing(RefuelingAccountMapping::getMappingKey, String.CASE_INSENSITIVE_ORDER))
				.forEach(m -> map.put(m.getMappingKey(), m));
		return map;
	}

	@Transactional
	public @Nullable RefuelingAccountMapping saveMapping(
			String mappingKey,
			@Nullable String accountFullName,
			@Nullable String defaultPaymentAccountFullName) {
		String normalizedKey = normalizeKey(mappingKey);
		if (accountFullName == null || accountFullName.isBlank()) {
			if (mappingRepo.existsById(normalizedKey)) {
				mappingRepo.deleteById(normalizedKey);
			}
			return null;
		}
		String cleanAcc = accountFullName.trim();
		String cleanPay = (defaultPaymentAccountFullName != null && !defaultPaymentAccountFullName.isBlank())
				? defaultPaymentAccountFullName.trim()
				: null;
		RefuelingAccountMapping mapping = mappingRepo.findById(normalizedKey)
				.orElseGet(() -> new RefuelingAccountMapping(normalizedKey, cleanAcc, cleanPay));
		mapping.setAccountFullName(cleanAcc);
		mapping.setDefaultPaymentAccountFullName(cleanPay);
		return mappingRepo.save(mapping);
	}

	public @Nullable RefuelingAccountMapping resolveMapping(@Nullable FuelType fuelType) {
		if (fuelType != null) {
			var specific = mappingRepo.findById(fuelType.name());
			if (specific.isPresent()) {
				return specific.get();
			}
		}
		return mappingRepo.findById(RefuelingAccountMapping.DEFAULT_KEY).orElse(null);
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
	public AccountingTransaction bookRefuelingInAccounting(
			Refueling refueling,
			@Nullable UUID paymentAccountId,
			@Nullable String paymentAccountFullNameOverride) {

		if (refueling.getAccountingTransactionId() != null) {
			throw new IllegalStateException("Refueling is already linked to an accounting transaction.");
		}
		if (refueling.getTotalCost() == null || refueling.getTotalCost().compareTo(BigDecimal.ZERO) <= 0) {
			throw new IllegalArgumentException("Refueling total cost must be positive to book in Accounting.");
		}
		RefuelingAccountMapping mapping = resolveMapping(refueling.getFuelType());
		if (mapping == null) {
			throw new IllegalStateException(
					"No accounting account mapped for refuelings. Configure the DEFAULT mapping under Account Mapping first.");
		}

		LocalDate entryDate = refueling.getFuelingDate().atZoneSameInstant(TimeZoneConfig.getZoneId()).toLocalDate();
		int targetYear = entryDate.getYear();
		AccountingBook book = bookService.resolveBook(targetYear);
		bookService.assertOpen(book);
		UUID bookId = Objects.requireNonNull(book.getId());

		AccountingAccount fuelAccount = accountRepo
				.findByBookIdAndFullNameIgnoreCase(bookId, mapping.getAccountFullName())
				.orElseThrow(() -> new IllegalStateException(
						"Mapped fuel account '" + mapping.getAccountFullName()
								+ "' does not exist in fiscal year " + targetYear
								+ ". Create it in /accounting or update the mapping."));
		if (fuelAccount.isPlaceholder()) {
			throw new IllegalStateException("Mapped account '" + fuelAccount.getFullName() + "' is a placeholder.");
		}

		AccountingAccount paymentAccount = resolvePaymentAccount(
				bookId, targetYear, paymentAccountId, paymentAccountFullNameOverride,
				mapping.getDefaultPaymentAccountFullName());

		BigDecimal amount = refueling.getTotalCost().abs().setScale(2, RoundingMode.HALF_UP);
		String carPrefix = (refueling.getCar() != null && refueling.getCar().getName() != null)
				? "[" + refueling.getCar().getName() + "] "
				: "";
		String stationLabel = refueling.getStation() != null && refueling.getStation().getName() != null
				? refueling.getStation().getName()
				: (refueling.getLocation() != null && !refueling.getLocation().isBlank() ? refueling.getLocation() : "Fuel");
		String description = carPrefix + "Refueling — " + stationLabel;

		StringBuilder memoBuilder = new StringBuilder();
		if (refueling.getLiters() != null) {
			memoBuilder.append(refueling.getLiters().setScale(2, RoundingMode.HALF_UP)).append(" L");
		}
		if (refueling.getCostPerLiter() != null) {
			if (!memoBuilder.isEmpty()) {
				memoBuilder.append(" @ ");
			}
			memoBuilder.append(refueling.getCostPerLiter().setScale(3, RoundingMode.HALF_UP)).append(" €/L");
		}
		if (refueling.getNote() != null && !refueling.getNote().isBlank()) {
			if (!memoBuilder.isEmpty()) {
				memoBuilder.append(" — ");
			}
			memoBuilder.append(refueling.getNote().trim());
		}
		String memo = memoBuilder.isEmpty() ? null : memoBuilder.toString();

		AccountingTransaction tx = accountingService.recordTransaction(
				entryDate,
				description,
				null,
				memo,
				List.of(
						new SplitInput(Objects.requireNonNull(fuelAccount.getId()), amount, memo),
						new SplitInput(Objects.requireNonNull(paymentAccount.getId()), amount.negate(), null)));

		refueling.setAccountingTransactionId(tx.getId());
		refuelingRepo.save(refueling);
		return tx;
	}

	@Transactional
	public AccountingTransaction bookRefuelingById(
			UUID refuelingId,
			@Nullable UUID paymentAccountId,
			@Nullable String paymentAccountFullNameOverride) {
		Refueling refueling = refuelingRepo.findById(refuelingId)
				.orElseThrow(() -> new IllegalArgumentException("Refueling not found: " + refuelingId));
		return bookRefuelingInAccounting(refueling, paymentAccountId, paymentAccountFullNameOverride);
	}

	public Map<UUID, UUID> findFuelAccountIdsByTxIds(Collection<UUID> txIds) {
		if (txIds.isEmpty()) {
			return Map.of();
		}
		Map<UUID, UUID> result = new HashMap<>();
		for (UUID txId : txIds) {
			List<AccountingSplit> splits = splitRepo.findByTransactionId(txId);
			splits.stream()
					.filter(s -> s.getAccount().getAccountType() == AccountType.EXPENSE)
					.findFirst()
					.or(() -> splits.stream().findFirst())
					.ifPresent(s -> result.put(txId, Objects.requireNonNull(s.getAccount().getId())));
		}
		return result;
	}

	public List<UnlinkedFuelSplit> findUnlinkedAccountingSplits(@Nullable Integer fiscalYear) {
		List<RefuelingAccountMapping> mappings = mappingRepo.findAll();
		if (mappings.isEmpty()) {
			return List.of();
		}

		Map<String, @Nullable FuelType> suggestedFuelByFullName = new HashMap<>();
		for (RefuelingAccountMapping m : mappings) {
			String keyLower = m.getAccountFullName().trim().toLowerCase(Locale.ROOT);
			FuelType ft = parseFuelTypeOrNull(m.getMappingKey());
			if (!suggestedFuelByFullName.containsKey(keyLower)
					|| (suggestedFuelByFullName.get(keyLower) == null && ft != null)) {
				suggestedFuelByFullName.put(keyLower, ft);
			}
		}

		Set<UUID> linkedTxIds = refuelingRepo.findLinkedAccountingTransactionIds();
		List<AccountingSplit> splits = splitRepo.findSplitsByAccountFullNamesLower(suggestedFuelByFullName.keySet());

		List<UnlinkedFuelSplit> result = new ArrayList<>();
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
			if (s.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
				continue;
			}
			String lowerFullName = s.getAccount().getFullName().toLowerCase(Locale.ROOT);
			result.add(new UnlinkedFuelSplit(
					Objects.requireNonNull(s.getId()),
					txId,
					tx.getEntryDate(),
					year,
					tx.getDescription(),
					s.getMemo(),
					s.getAccount().getFullName(),
					s.getAmount(),
					suggestedFuelByFullName.get(lowerFullName)));
		}
		return result;
	}

	@Transactional
	public Refueling importAccountingSplitAsRefueling(
			UUID splitId,
			Long carId,
			BigDecimal liters,
			@Nullable FuelType fuelType,
			@Nullable BigDecimal odometer) {

		AccountingSplit split = splitRepo.findById(splitId)
				.orElseThrow(() -> new IllegalArgumentException("Accounting split not found: " + splitId));
		AccountingTransaction tx = Objects.requireNonNull(split.getTransaction());
		UUID txId = Objects.requireNonNull(tx.getId());
		if (refuelingRepo.existsByAccountingTransactionId(txId)) {
			throw new IllegalStateException("This accounting transaction is already linked to a refueling.");
		}
		Car car = carRepo.findById(carId)
				.orElseThrow(() -> new IllegalArgumentException("Vehicle not found: " + carId));
		if (liters.compareTo(BigDecimal.ZERO) <= 0) {
			throw new IllegalArgumentException("Liters must be positive.");
		}

		Refueling refueling = new Refueling();
		refueling.setCar(car);
		refueling.setFuelingDate(OffsetDateTime.of(
				tx.getEntryDate(), LocalTime.NOON,
				TimeZoneConfig.getZoneId().getRules().getOffset(tx.getEntryDate().atTime(12, 0))));
		refueling.setLiters(liters.setScale(2, RoundingMode.HALF_UP));
		refueling.setTotalCost(split.getAmount().abs().setScale(2, RoundingMode.HALF_UP));
		refueling.setFuelType(fuelType != null ? fuelType : FuelType.SUPER_E10);
		refueling.setFuelingType(FuelingType.FULL);
		refueling.setOdometer(odometer);
		refueling.setLocation(tx.getDescription());
		refueling.setNote(split.getMemo());
		refueling.setAccountingTransactionId(txId);
		refueling.autoCalculateMetrics();
		return refuelingRepo.save(refueling);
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

	private static String normalizeKey(String key) {
		String trimmed = key.trim().toUpperCase(Locale.ROOT);
		if (trimmed.isEmpty() || RefuelingAccountMapping.DEFAULT_KEY.equals(trimmed)) {
			return RefuelingAccountMapping.DEFAULT_KEY;
		}
		// Validate against FuelType enum if non-DEFAULT
		return FuelType.valueOf(trimmed).name();
	}

	private static @Nullable FuelType parseFuelTypeOrNull(String key) {
		if (RefuelingAccountMapping.DEFAULT_KEY.equalsIgnoreCase(key)) {
			return null;
		}
		try {
			return FuelType.valueOf(key.trim().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException ex) {
			return null;
		}
	}
}
