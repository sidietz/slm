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

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingSplitRepository;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.Gift;
import de.oberamsystems.slm.model.GiftAccountMapping;
import de.oberamsystems.slm.model.GiftAccountMappingRepository;
import de.oberamsystems.slm.model.GiftDirection;
import de.oberamsystems.slm.model.GiftOccasion;
import de.oberamsystems.slm.model.GiftRepository;
import de.oberamsystems.slm.model.GiftStatus;
import de.oberamsystems.slm.model.Human;
import de.oberamsystems.slm.model.HumanRepository;
import de.oberamsystems.slm.service.AccountingService.SplitInput;

@Service
public class GiftAccountingService {

	public static final String DEFAULT_FALLBACK_PAYMENT_ACCOUNT = "Aktiva:Barvermögen:Girokonto";

	public record UnlinkedGiftSplit(
			UUID splitId,
			UUID transactionId,
			LocalDate entryDate,
			int fiscalYear,
			String description,
			@Nullable String memo,
			String accountFullName,
			BigDecimal amount,
			GiftDirection suggestedDirection) {
	}

	private final GiftAccountMappingRepository mappingRepo;
	private final GiftRepository giftRepo;
	private final HumanRepository humanRepo;
	private final AccountingBookService bookService;
	private final AccountingAccountRepository accountRepo;
	private final AccountingSplitRepository splitRepo;
	private final AccountingService accountingService;

	public GiftAccountingService(
			GiftAccountMappingRepository mappingRepo,
			GiftRepository giftRepo,
			HumanRepository humanRepo,
			AccountingBookService bookService,
			AccountingAccountRepository accountRepo,
			AccountingSplitRepository splitRepo,
			AccountingService accountingService) {
		this.mappingRepo = mappingRepo;
		this.giftRepo = giftRepo;
		this.humanRepo = humanRepo;
		this.bookService = bookService;
		this.accountRepo = accountRepo;
		this.splitRepo = splitRepo;
		this.accountingService = accountingService;
	}

	public Map<GiftDirection, GiftAccountMapping> getMappingsMap() {
		Map<GiftDirection, GiftAccountMapping> map = new EnumMap<>(GiftDirection.class);
		for (GiftAccountMapping m : mappingRepo.findAll()) {
			map.put(m.getDirection(), m);
		}
		return map;
	}

	@Transactional
	public @Nullable GiftAccountMapping saveMapping(
			GiftDirection direction,
			@Nullable String accountFullName,
			@Nullable String defaultPaymentAccountFullName) {
		if (accountFullName == null || accountFullName.isBlank()) {
			if (mappingRepo.existsById(direction)) {
				mappingRepo.deleteById(direction);
			}
			return null;
		}
		String cleanAcc = accountFullName.trim();
		String cleanPay = (defaultPaymentAccountFullName != null && !defaultPaymentAccountFullName.isBlank())
				? defaultPaymentAccountFullName.trim()
				: null;
		GiftAccountMapping mapping = mappingRepo.findById(direction)
				.orElseGet(() -> new GiftAccountMapping(direction, cleanAcc, cleanPay));
		mapping.setAccountFullName(cleanAcc);
		mapping.setDefaultPaymentAccountFullName(cleanPay);
		return mappingRepo.save(mapping);
	}

	public List<AccountingAccount> listPostableGiftAccountsInActiveBook() {
		UUID bookId = Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId());
		return accountRepo.findByBookIdAndPlaceholderFalseOrderByFullNameAsc(bookId).stream()
				.filter(a -> a.getAccountType() == AccountType.EXPENSE || a.getAccountType() == AccountType.INCOME)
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
	public AccountingTransaction bookGiftInAccounting(
			Gift gift,
			@Nullable UUID paymentAccountId,
			@Nullable String paymentAccountFullNameOverride) {

		if (gift.getAccountingTransaction() != null) {
			throw new IllegalStateException("Gift is already linked to an accounting transaction.");
		}
		if (gift.getStatus() == GiftStatus.CANCELLED) {
			throw new IllegalStateException("Cancelled gifts cannot be booked in Accounting.");
		}
		if (gift.getPrice() == null || gift.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
			throw new IllegalArgumentException("A positive gift price is required to book in Accounting.");
		}

		GiftAccountMapping mapping = mappingRepo.findById(gift.getDirection())
				.orElseThrow(() -> new IllegalStateException(
						"No accounting account mapped for gift direction '" + gift.getDirection().getDisplayName()
								+ "'. Configure it under Account Mapping first."));

		LocalDate entryDate = gift.getPurchaseDate() != null
				? gift.getPurchaseDate()
				: (gift.getOccasionDate() != null
						? gift.getOccasionDate()
						: LocalDate.now(TimeZoneConfig.getZoneId()));

		int targetYear = entryDate.getYear();
		AccountingBook book = bookService.resolveBook(targetYear);
		bookService.assertOpen(book);
		UUID bookId = Objects.requireNonNull(book.getId());

		AccountingAccount giftAccount = accountRepo
				.findByBookIdAndFullNameIgnoreCase(bookId, mapping.getAccountFullName())
				.orElseThrow(() -> new IllegalStateException(
						"Mapped account '" + mapping.getAccountFullName()
								+ "' does not exist in fiscal year " + targetYear
								+ ". Create it in /accounting or update the mapping."));
		if (giftAccount.isPlaceholder()) {
			throw new IllegalStateException("Mapped account '" + giftAccount.getFullName() + "' is a placeholder.");
		}

		AccountingAccount paymentAccount = resolvePaymentAccount(
				bookId, targetYear, paymentAccountId, paymentAccountFullNameOverride,
				mapping.getDefaultPaymentAccountFullName());

		BigDecimal absAmount = gift.getPrice().abs().setScale(2, RoundingMode.HALF_UP);
		// GIVEN: Debit EXPENSE (+), Credit Payment (-).
		// RECEIVED: Credit INCOME (-), Debit Payment (+).
		BigDecimal giftSplitAmount = (gift.getDirection() == GiftDirection.RECEIVED)
				? absAmount.negate()
				: absAmount;
		BigDecimal paymentSplitAmount = giftSplitAmount.negate();

		String contactName = gift.getHuman() != null ? gift.getHuman().getFullName() : "";
		String prefix = (gift.getDirection() == GiftDirection.RECEIVED ? "Geschenk von " : "Geschenk für ")
				+ (contactName.isBlank() ? "" : contactName + ": ");
		String description = prefix + gift.getTitle();
		String memo = gift.getNotes();

		AccountingTransaction tx = accountingService.recordTransaction(
				entryDate,
				description,
				null,
				memo,
				List.of(
						new SplitInput(Objects.requireNonNull(giftAccount.getId()), giftSplitAmount, memo),
						new SplitInput(Objects.requireNonNull(paymentAccount.getId()), paymentSplitAmount, null)));

		if (gift.getDirection() == GiftDirection.GIVEN && gift.getPurchaseDate() == null) {
			gift.setPurchaseDate(entryDate);
		}
		gift.setAccountingTransaction(tx);
		giftRepo.save(gift);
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

	public List<UnlinkedGiftSplit> findUnlinkedAccountingSplits(@Nullable Integer fiscalYear) {
		List<GiftAccountMapping> mappings = mappingRepo.findAll();
		if (mappings.isEmpty()) {
			return List.of();
		}

		Map<String, GiftDirection> directionByFullName = new HashMap<>();
		for (GiftAccountMapping m : mappings) {
			directionByFullName.putIfAbsent(m.getAccountFullName().trim().toLowerCase(Locale.ROOT), m.getDirection());
		}

		Set<UUID> linkedTxIds = giftRepo.findLinkedAccountingTransactionIds();
		List<AccountingSplit> splits = splitRepo.findSplitsByAccountFullNamesLower(directionByFullName.keySet());

		List<UnlinkedGiftSplit> result = new ArrayList<>();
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
			GiftDirection suggested = s.getAccount().getAccountType() == AccountType.INCOME
					? GiftDirection.RECEIVED
					: directionByFullName.getOrDefault(lowerFullName, GiftDirection.GIVEN);

			result.add(new UnlinkedGiftSplit(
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
	public Gift importAccountingSplitAsGift(
			UUID splitId,
			Long humanId,
			GiftDirection direction,
			GiftOccasion occasion) {

		AccountingSplit split = splitRepo.findById(splitId)
				.orElseThrow(() -> new IllegalArgumentException("Accounting split not found: " + splitId));
		AccountingTransaction tx = Objects.requireNonNull(split.getTransaction());
		UUID txId = Objects.requireNonNull(tx.getId());
		if (giftRepo.existsByAccountingTransactionId(txId)) {
			throw new IllegalStateException("This accounting transaction is already linked to a gift.");
		}
		Human human = humanRepo.findById(humanId)
				.orElseThrow(() -> new IllegalArgumentException("Contact not found: " + humanId));

		BigDecimal absAmount = split.getAmount().abs().setScale(2, RoundingMode.HALF_UP);
		String title = (tx.getDescription() != null && !tx.getDescription().isBlank())
				? tx.getDescription().trim()
				: "Gift";

		Gift gift = new Gift();
		gift.setTitle(title);
		gift.setHuman(human);
		gift.setDirection(direction);
		gift.setOccasion(occasion);
		gift.setOccasionYear(tx.getEntryDate().getYear());
		gift.setPurchaseDate(tx.getEntryDate());
		gift.setStatus(direction == GiftDirection.RECEIVED ? GiftStatus.RECEIVED : GiftStatus.BOUGHT);
		gift.setPrice(absAmount);
		gift.setNotes(split.getMemo());
		gift.setAccountingTransaction(tx);
		return giftRepo.save(gift);
	}
}
