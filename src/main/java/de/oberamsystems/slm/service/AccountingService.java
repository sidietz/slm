package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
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
import de.oberamsystems.slm.model.AccountingTransactionRepository;
import de.oberamsystems.slm.model.ReconcileState;

@Service
public class AccountingService {

	public record SplitInput(
			UUID accountId,
			BigDecimal amount,
			@Nullable String memo,
			@Nullable BigDecimal nativeAmount,
			@Nullable BigDecimal exchangeRate) {
		public SplitInput(UUID accountId, BigDecimal amount, @Nullable String memo) {
			this(accountId, amount, memo, null, null);
		}
	}

	public record AccountTreeRow(
			AccountingAccount account,
			int depth,
			boolean hasChildren,
			BigDecimal directBalance,
			BigDecimal rollupBalance) {
	}

	public record RegisterRow(
			UUID transactionId,
			UUID splitId,
			LocalDate entryDate,
			@Nullable String num,
			String description,
			String counterAccount,
			@Nullable String memo,
			BigDecimal splitDelta,
			BigDecimal runningBalance,
			ReconcileState reconcileState,
			int splitCount,
			boolean taxRelevant) {
	}

	public record ReconciliationSnapshot(
			BigDecimal reconciledBalance,
			BigDecimal clearedBalance,
			int clearedCount) {
	}

	public record DescriptionSuggestion(
			String description,
			@Nullable UUID counterAccountId,
			@Nullable String counterAccountFullName) {
	}

	public record LedgerSummary(
			BigDecimal totalAssets,
			BigDecimal totalLiabilities,
			BigDecimal netWorth,
			BigDecimal monthIncome,
			BigDecimal monthExpense,
			BigDecimal monthNet,
			long accountCount,
			long transactionCount) {
	}

	private final AccountingAccountRepository accountRepo;
	private final AccountingTransactionRepository transactionRepo;
	private final AccountingSplitRepository splitRepo;
	private final AccountingBookService bookService;
	private final TaxItemService taxItemService;

	public AccountingService(
			AccountingAccountRepository accountRepo,
			AccountingTransactionRepository transactionRepo,
			AccountingSplitRepository splitRepo,
			AccountingBookService bookService,
			TaxItemService taxItemService) {
		this.accountRepo = accountRepo;
		this.transactionRepo = transactionRepo;
		this.splitRepo = splitRepo;
		this.bookService = bookService;
		this.taxItemService = taxItemService;
	}

	public static BigDecimal toDisplayBalance(AccountType type, BigDecimal rawNetDebit) {
		BigDecimal scaled = rawNetDebit.setScale(2, RoundingMode.HALF_UP);
		return type.isDebitNormal() ? scaled : scaled.negate();
	}

	@Transactional
	public AccountingAccount createAccount(
			@Nullable UUID parentId,
			AccountType accountType,
			String name,
			@Nullable String code,
			@Nullable String description,
			@Nullable String color,
			@Nullable String notes,
			String currency,
			boolean placeholder,
			boolean hidden,
			boolean taxRelated) {
		return createAccount(bookService.getOrCreateDefaultBook(), parentId, accountType, name, code, description,
				color, notes, currency, placeholder, hidden, taxRelated);
	}

	@Transactional
	public AccountingAccount createAccount(
			AccountingBook book,
			@Nullable UUID parentId,
			AccountType accountType,
			String name,
			@Nullable String code,
			@Nullable String description,
			@Nullable String color,
			@Nullable String notes,
			String currency,
			boolean placeholder,
			boolean hidden,
			boolean taxRelated) {

		bookService.assertOpen(book);
		UUID bookId = Objects.requireNonNull(book.getId());

		String cleanName = name.trim();
		if (cleanName.isEmpty()) {
			throw new IllegalArgumentException("Account name is required.");
		}
		if (cleanName.contains(":")) {
			throw new IllegalArgumentException("Account short name must not contain ':' (reserved for hierarchy paths).");
		}

		AccountingAccount parent = null;
		String fullName = cleanName;
		if (parentId != null) {
			parent = accountRepo.findById(parentId)
					.orElseThrow(() -> new IllegalArgumentException("Parent account not found: " + parentId));
			if (!bookId.equals(parent.getBook().getId())) {
				throw new IllegalArgumentException("Parent account belongs to a different fiscal year.");
			}
			fullName = parent.getFullName() + ":" + cleanName;
		}

		if (accountRepo.findByBookIdAndFullNameIgnoreCase(bookId, fullName).isPresent()) {
			throw new IllegalArgumentException("An account with path '" + fullName + "' already exists.");
		}

		AccountingAccount account = new AccountingAccount();
		account.setBook(book);
		account.setParent(parent);
		account.setAccountType(accountType);
		account.setName(cleanName);
		account.setFullName(fullName);
		account.setCode(blankToNull(code));
		account.setDescription(blankToNull(description));
		account.setColor(blankToNull(color));
		account.setNotes(blankToNull(notes));
		account.setCurrency(currency == null || currency.isBlank() ? "EUR" : currency.trim().toUpperCase(Locale.ROOT));
		account.setPlaceholder(placeholder);
		account.setHidden(hidden);
		account.setTaxRelated(taxRelated);
		return accountRepo.save(account);
	}

	@Transactional
	public AccountingTransaction recordTransaction(
			LocalDate entryDate,
			String description,
			@Nullable String num,
			@Nullable String notes,
			List<SplitInput> splitInputs) {

		String cleanDesc = description != null ? description.trim() : "";
		if (cleanDesc.isEmpty()) {
			throw new IllegalArgumentException("Transaction description is required.");
		}
		if (splitInputs == null || splitInputs.size() < 2) {
			throw new IllegalArgumentException("A double-entry transaction requires at least 2 splits.");
		}

		BigDecimal sum = BigDecimal.ZERO;
		AccountingTransaction tx = new AccountingTransaction();
		tx.setEntryDate(entryDate);
		tx.setDescription(cleanDesc);
		tx.setNum(blankToNull(num));
		tx.setNotes(blankToNull(notes));

		AccountingBook book = null;
		for (SplitInput si : splitInputs) {
			if (si.amount() == null || si.amount().compareTo(BigDecimal.ZERO) == 0) {
				throw new IllegalArgumentException("Every split must have a non-zero amount.");
			}
			BigDecimal scaledAmount = si.amount().setScale(2, RoundingMode.HALF_UP);
			AccountingAccount account = accountRepo.findById(si.accountId())
					.orElseThrow(() -> new IllegalArgumentException("Account not found: " + si.accountId()));
			if (account.isPlaceholder()) {
				throw new IllegalArgumentException("Cannot post to placeholder account: " + account.getFullName());
			}
			if (book == null) {
				book = account.getBook();
				bookService.assertOpen(book);
			} else if (!Objects.equals(book.getId(), account.getBook().getId())) {
				throw new IllegalArgumentException("All splits in a transaction must belong to the same fiscal year.");
			}
			sum = sum.add(scaledAmount);
			AccountingSplit split = new AccountingSplit(account, scaledAmount, blankToNull(si.memo()));
			if (account.isTaxRelated() && (account.getAccountType() == AccountType.EXPENSE || account.getAccountType() == AccountType.INCOME)) {
				split.setTaxRelevant(true);
			}
			if (si.nativeAmount() != null) {
				split.setNativeAmount(si.nativeAmount().setScale(2, RoundingMode.HALF_UP));
			}
			if (si.exchangeRate() != null && si.exchangeRate().compareTo(BigDecimal.ZERO) > 0) {
				split.setExchangeRate(si.exchangeRate().setScale(6, RoundingMode.HALF_UP));
			}
			tx.addSplit(split);
		}

		if (book == null) {
			book = bookService.getOrCreateDefaultBook();
			bookService.assertOpen(book);
		}
		tx.setBook(book);

		if (sum.compareTo(BigDecimal.ZERO) != 0) {
			throw new IllegalArgumentException(
					"Transaction is unbalanced by " + sum.toPlainString() + " EUR (splits must sum to 0.00).");
		}

		AccountingTransaction saved = transactionRepo.saveAndFlush(tx);
		for (AccountingSplit s : saved.getSplits()) {
			if (s.isTaxRelevant()) {
				taxItemService.syncFromSplit(s);
			}
		}
		return saved;
	}

	@Transactional
	public void deleteTransaction(UUID transactionId) {
		AccountingTransaction tx = transactionRepo.findById(transactionId)
				.orElseThrow(() -> new IllegalArgumentException("Transaction not found: " + transactionId));
		bookService.assertOpen(tx.getBook());
		transactionRepo.delete(tx);
	}

	public Map<UUID, BigDecimal> getRawBalancesByAccount() {
		Map<UUID, BigDecimal> map = new HashMap<>();
		for (Object[] row : splitRepo.sumAmountsByAccount()) {
			UUID accountId = (UUID) row[0];
			BigDecimal amount = row[1] instanceof BigDecimal bd ? bd : new BigDecimal(row[1].toString());
			map.put(accountId, amount.setScale(2, RoundingMode.HALF_UP));
		}
		return map;
	}

	public Map<UUID, BigDecimal> getRawBalancesByAccountBetween(LocalDate from, LocalDate to) {
		Map<UUID, BigDecimal> map = new HashMap<>();
		for (Object[] row : splitRepo.sumAmountsByAccountBetween(from, to)) {
			UUID accountId = (UUID) row[0];
			BigDecimal amount = row[1] instanceof BigDecimal bd ? bd : new BigDecimal(row[1].toString());
			map.put(accountId, amount.setScale(2, RoundingMode.HALF_UP));
		}
		return map;
	}

	public Map<UUID, BigDecimal> getRawBalancesByAccountForBook(UUID bookId) {
		Map<UUID, BigDecimal> map = new HashMap<>();
		for (Object[] row : splitRepo.sumAmountsByAccountForBook(bookId)) {
			UUID accountId = (UUID) row[0];
			BigDecimal amount = row[1] instanceof BigDecimal bd ? bd : new BigDecimal(row[1].toString());
			map.put(accountId, amount.setScale(2, RoundingMode.HALF_UP));
		}
		return map;
	}

	public Map<UUID, BigDecimal> getRawBalancesByAccountForBookBetween(UUID bookId, LocalDate from, LocalDate to) {
		Map<UUID, BigDecimal> map = new HashMap<>();
		for (Object[] row : splitRepo.sumAmountsByAccountForBookBetween(bookId, from, to)) {
			UUID accountId = (UUID) row[0];
			BigDecimal amount = row[1] instanceof BigDecimal bd ? bd : new BigDecimal(row[1].toString());
			map.put(accountId, amount.setScale(2, RoundingMode.HALF_UP));
		}
		return map;
	}

	public List<AccountTreeRow> getAccountTreeRows() {
		return getAccountTreeRows(Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId()));
	}

	public List<AccountTreeRow> getAccountTreeRows(UUID bookId) {
		List<AccountingAccount> all = accountRepo.findByBookIdOrderByFullNameAsc(bookId);
		Map<UUID, BigDecimal> rawBalances = getRawBalancesByAccountForBook(bookId);
		Map<UUID, List<AccountingAccount>> childrenByParent = new HashMap<>();
		List<AccountingAccount> roots = new ArrayList<>();

		for (AccountingAccount a : all) {
			if (a.getParent() == null || a.getParent().getId() == null) {
				roots.add(a);
			} else {
				childrenByParent.computeIfAbsent(a.getParent().getId(), k -> new ArrayList<>()).add(a);
			}
		}

		Comparator<AccountingAccount> rootOrder = Comparator
				.comparingInt((AccountingAccount a) -> rootTypeOrder(a.getAccountType()))
				.thenComparing(AccountingAccount::getName, String.CASE_INSENSITIVE_ORDER);
		roots.sort(rootOrder);
		for (List<AccountingAccount> children : childrenByParent.values()) {
			children.sort(Comparator.comparing(AccountingAccount::getName, String.CASE_INSENSITIVE_ORDER));
		}

		Map<UUID, BigDecimal> rawRollups = new HashMap<>();
		for (AccountingAccount root : roots) {
			computeRawRollup(root, childrenByParent, rawBalances, rawRollups);
		}

		List<AccountTreeRow> rows = new ArrayList<>(all.size());
		for (AccountingAccount root : roots) {
			appendTreeRows(root, 0, childrenByParent, rawBalances, rawRollups, rows);
		}
		return rows;
	}

	public LedgerSummary getLedgerSummary() {
		return getLedgerSummary(Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId()));
	}

	public LedgerSummary getLedgerSummary(UUID bookId) {
		List<AccountingAccount> all = accountRepo.findByBookIdOrderByFullNameAsc(bookId);
		Map<UUID, BigDecimal> allTimeRaw = getRawBalancesByAccountForBook(bookId);

		LocalDate today = LocalDate.now(TimeZoneConfig.getZoneId());
		LocalDate monthStart = today.withDayOfMonth(1);
		Map<UUID, BigDecimal> monthRaw = getRawBalancesByAccountForBookBetween(bookId, monthStart, today);

		BigDecimal totalAssets = BigDecimal.ZERO;
		BigDecimal totalLiabilities = BigDecimal.ZERO;
		BigDecimal monthIncome = BigDecimal.ZERO;
		BigDecimal monthExpense = BigDecimal.ZERO;

		for (AccountingAccount a : all) {
			UUID id = a.getId();
			if (id == null) {
				continue;
			}
			BigDecimal raw = allTimeRaw.getOrDefault(id, BigDecimal.ZERO);
			if (a.getAccountType().isAssetCategory()) {
				totalAssets = totalAssets.add(toDisplayBalance(a.getAccountType(), raw));
			} else if (a.getAccountType().isLiabilityCategory()) {
				totalLiabilities = totalLiabilities.add(toDisplayBalance(a.getAccountType(), raw));
			}

			BigDecimal mRaw = monthRaw.getOrDefault(id, BigDecimal.ZERO);
			if (a.getAccountType() == AccountType.INCOME) {
				monthIncome = monthIncome.add(toDisplayBalance(a.getAccountType(), mRaw));
			} else if (a.getAccountType() == AccountType.EXPENSE) {
				monthExpense = monthExpense.add(toDisplayBalance(a.getAccountType(), mRaw));
			}
		}

		return new LedgerSummary(
				totalAssets.setScale(2, RoundingMode.HALF_UP),
				totalLiabilities.setScale(2, RoundingMode.HALF_UP),
				totalAssets.subtract(totalLiabilities).setScale(2, RoundingMode.HALF_UP),
				monthIncome.setScale(2, RoundingMode.HALF_UP),
				monthExpense.setScale(2, RoundingMode.HALF_UP),
				monthIncome.subtract(monthExpense).setScale(2, RoundingMode.HALF_UP),
				all.size(),
				transactionRepo.countByBookId(bookId));
	}

	public List<RegisterRow> getRegisterRows(AccountingAccount account) {
		UUID accountId = account.getId();
		if (accountId == null) {
			return List.of();
		}
		List<AccountingTransaction> txs = transactionRepo.findByAccountIdOrderByEntryDateAsc(accountId);
		List<RegisterRow> rows = new ArrayList<>();
		BigDecimal running = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

		for (AccountingTransaction tx : txs) {
			List<AccountingSplit> splits = tx.getSplits();
			for (AccountingSplit sp : splits) {
				if (accountId.equals(sp.getAccount().getId())) {
					BigDecimal delta = toDisplayBalance(account.getAccountType(), sp.getAmount());
					running = running.add(delta).setScale(2, RoundingMode.HALF_UP);

					String counter;
					if (splits.size() == 2) {
						counter = splits.stream()
								.filter(other -> !other.equals(sp))
								.map(other -> other.getAccount().getFullName())
								.findFirst()
								.orElse("—");
					} else {
						counter = "-- Split Transaction (" + splits.size() + " splits) --";
					}

					rows.add(new RegisterRow(
							tx.getId() != null ? tx.getId() : accountId,
							sp.getId() != null ? sp.getId() : accountId,
							tx.getEntryDate(),
							tx.getNum(),
							tx.getDescription(),
							counter,
							sp.getMemo(),
							delta,
							running,
							sp.getReconcileState(),
							splits.size(),
							sp.isTaxRelevant()));
				}
			}
		}

		Collections.reverse(rows);
		return rows;
	}

	@Transactional
	public AccountingSplit updateSplitReconcileState(UUID splitId, ReconcileState state) {
		AccountingSplit split = splitRepo.findById(splitId)
				.orElseThrow(() -> new IllegalArgumentException("Split not found: " + splitId));
		bookService.assertOpen(split.getAccount().getBook());
		split.setReconcileState(state);
		return splitRepo.save(split);
	}

	@Transactional
	public AccountingSplit cycleSplitReconcileState(UUID splitId) {
		AccountingSplit split = splitRepo.findById(splitId)
				.orElseThrow(() -> new IllegalArgumentException("Split not found: " + splitId));
		bookService.assertOpen(split.getAccount().getBook());
		ReconcileState next = switch (split.getReconcileState()) {
			case NEW -> ReconcileState.CLEARED;
			case CLEARED -> ReconcileState.RECONCILED;
			case RECONCILED -> ReconcileState.NEW;
		};
		split.setReconcileState(next);
		return splitRepo.save(split);
	}

	public ReconciliationSnapshot getReconciliationSnapshot(AccountingAccount account, @Nullable LocalDate statementDate) {
		UUID accountId = account.getId();
		if (accountId == null) {
			return new ReconciliationSnapshot(BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2), 0);
		}
		BigDecimal reconciledRaw = BigDecimal.ZERO;
		BigDecimal clearedRaw = BigDecimal.ZERO;
		int clearedCount = 0;

		for (AccountingTransaction tx : transactionRepo.findByAccountIdOrderByEntryDateAsc(accountId)) {
			if (statementDate != null && tx.getEntryDate().isAfter(statementDate)) {
				continue;
			}
			for (AccountingSplit sp : tx.getSplits()) {
				if (accountId.equals(sp.getAccount().getId())) {
					if (sp.getReconcileState() == ReconcileState.RECONCILED) {
						reconciledRaw = reconciledRaw.add(sp.getAmount());
						clearedRaw = clearedRaw.add(sp.getAmount());
					} else if (sp.getReconcileState() == ReconcileState.CLEARED) {
						clearedRaw = clearedRaw.add(sp.getAmount());
						clearedCount++;
					}
				}
			}
		}

		return new ReconciliationSnapshot(
				toDisplayBalance(account.getAccountType(), reconciledRaw),
				toDisplayBalance(account.getAccountType(), clearedRaw),
				clearedCount);
	}

	@Transactional
	public int finalizeReconciliation(UUID accountId, LocalDate statementDate) {
		AccountingAccount acc = accountRepo.findById(accountId)
				.orElseThrow(() -> new IllegalArgumentException("Account not found: " + accountId));
		bookService.assertOpen(acc.getBook());
		int promoted = 0;
		for (AccountingTransaction tx : transactionRepo.findByAccountIdOrderByEntryDateAsc(accountId)) {
			if (tx.getEntryDate().isAfter(statementDate)) {
				continue;
			}
			for (AccountingSplit sp : tx.getSplits()) {
				if (accountId.equals(sp.getAccount().getId()) && sp.getReconcileState() == ReconcileState.CLEARED) {
					sp.setReconcileState(ReconcileState.RECONCILED);
					splitRepo.save(sp);
					promoted++;
				}
			}
		}
		return promoted;
	}

	public List<AccountingTransaction> searchTransactions(
			@Nullable String query,
			@Nullable UUID accountId,
			@Nullable LocalDate from,
			@Nullable LocalDate to,
			@Nullable BigDecimal minAmount,
			@Nullable BigDecimal maxAmount,
			@Nullable ReconcileState reconcileState) {
		return searchTransactions(Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId()),
				query, accountId, from, to, minAmount, maxAmount, reconcileState);
	}

	public List<AccountingTransaction> searchTransactions(
			UUID bookId,
			@Nullable String query,
			@Nullable UUID accountId,
			@Nullable LocalDate from,
			@Nullable LocalDate to,
			@Nullable BigDecimal minAmount,
			@Nullable BigDecimal maxAmount,
			@Nullable ReconcileState reconcileState) {

		String needle = (query != null && !query.isBlank()) ? query.trim().toLowerCase(Locale.ROOT) : null;
		String accountPrefixLower = null;
		if (accountId != null) {
			AccountingAccount acc = accountRepo.findById(accountId).orElse(null);
			if (acc != null) {
				accountPrefixLower = acc.getFullName().toLowerCase(Locale.ROOT);
			}
		}
		final String prefix = accountPrefixLower;

		return transactionRepo.findByBookIdWithSplitsOrderByEntryDateDesc(bookId).stream()
				.filter(tx -> from == null || !tx.getEntryDate().isBefore(from))
				.filter(tx -> to == null || !tx.getEntryDate().isAfter(to))
				.filter(tx -> needle == null
						|| tx.getDescription().toLowerCase(Locale.ROOT).contains(needle)
						|| (tx.getNum() != null && tx.getNum().toLowerCase(Locale.ROOT).contains(needle))
						|| (tx.getNotes() != null && tx.getNotes().toLowerCase(Locale.ROOT).contains(needle))
						|| tx.getSplits().stream().anyMatch(sp -> sp.getMemo() != null
								&& sp.getMemo().toLowerCase(Locale.ROOT).contains(needle)))
				.filter(tx -> prefix == null || tx.getSplits().stream().anyMatch(sp -> {
					String fn = sp.getAccount().getFullName().toLowerCase(Locale.ROOT);
					return fn.equals(prefix) || fn.startsWith(prefix + ":");
				}))
				.filter(tx -> reconcileState == null || tx.getSplits().stream()
						.anyMatch(sp -> sp.getReconcileState() == reconcileState))
				.filter(tx -> {
					if (minAmount == null && maxAmount == null) {
						return true;
					}
					BigDecimal txDebitVolume = tx.getSplits().stream()
							.map(AccountingSplit::getAmount)
							.filter(a -> a.signum() > 0)
							.reduce(BigDecimal.ZERO, BigDecimal::add);
					if (minAmount != null && txDebitVolume.compareTo(minAmount) < 0) return false;
					if (maxAmount != null && txDebitVolume.compareTo(maxAmount) > 0) return false;
					return true;
				})
				.toList();
	}

	public List<DescriptionSuggestion> getDescriptionSuggestions(@Nullable String query) {
		String needle = (query != null && !query.isBlank()) ? query.trim().toLowerCase(Locale.ROOT) : "";
		Map<String, DescriptionSuggestion> seen = new java.util.LinkedHashMap<>();

		for (AccountingTransaction tx : transactionRepo.findAllWithSplitsOrderByEntryDateDesc()) {
			String desc = tx.getDescription();
			String key = desc.toLowerCase(Locale.ROOT);
			if (!needle.isEmpty() && !key.contains(needle)) {
				continue;
			}
			if (!seen.containsKey(key)) {
				AccountingAccount counter = tx.getSplits().stream()
						.map(AccountingSplit::getAccount)
						.filter(a -> a.getAccountType() == AccountType.EXPENSE || a.getAccountType() == AccountType.INCOME)
						.findFirst()
						.orElse(tx.getSplits().isEmpty() ? null : tx.getSplits().get(0).getAccount());
				seen.put(key, new DescriptionSuggestion(
						desc,
						counter != null ? counter.getId() : null,
						counter != null ? counter.getFullName() : null));
				if (seen.size() >= 8) {
					break;
				}
			}
		}
		return new ArrayList<>(seen.values());
	}

	public @Nullable UUID suggestCounterAccountId(String description, UUID targetAccountId) {
		String needle = description.trim().toLowerCase(Locale.ROOT);
		if (needle.isEmpty()) {
			return null;
		}
		for (AccountingTransaction tx : transactionRepo.findAllWithSplitsOrderByEntryDateDesc()) {
			String txDesc = tx.getDescription().toLowerCase(Locale.ROOT);
			if (txDesc.equals(needle) || txDesc.contains(needle) || needle.contains(txDesc)) {
				for (AccountingSplit sp : tx.getSplits()) {
					if (sp.getAccount().getId() != null && !targetAccountId.equals(sp.getAccount().getId())) {
						return sp.getAccount().getId();
					}
				}
			}
		}
		return null;
	}

	public AccountingAccount resolveAccountByIdOrFullName(@Nullable String accountIdStr, @Nullable String fullName) {
		return resolveAccountByIdOrFullName(Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId()),
				accountIdStr, fullName);
	}

	public AccountingAccount resolveAccountByIdOrFullName(
			UUID bookId,
			@Nullable String accountIdStr,
			@Nullable String fullName) {
		if (accountIdStr != null && !accountIdStr.isBlank()) {
			UUID id = UUID.fromString(accountIdStr.trim());
			return accountRepo.findById(id)
					.orElseThrow(() -> new IllegalArgumentException("Account not found with ID: " + accountIdStr));
		}
		if (fullName != null && !fullName.isBlank()) {
			String needle = fullName.trim();
			return accountRepo.findByBookIdAndFullNameIgnoreCase(bookId, needle)
					.orElseThrow(() -> new IllegalArgumentException("Account not found with fullName: " + fullName));
		}
		throw new IllegalArgumentException("Either accountId or accountFullName must be provided.");
	}

	private BigDecimal computeRawRollup(
			AccountingAccount node,
			Map<UUID, List<AccountingAccount>> childrenByParent,
			Map<UUID, BigDecimal> rawBalances,
			Map<UUID, BigDecimal> rawRollups) {
		UUID id = node.getId();
		BigDecimal sum = id != null ? rawBalances.getOrDefault(id, BigDecimal.ZERO) : BigDecimal.ZERO;
		if (id != null) {
			List<AccountingAccount> children = childrenByParent.get(id);
			if (children != null) {
				for (AccountingAccount child : children) {
					sum = sum.add(computeRawRollup(child, childrenByParent, rawBalances, rawRollups));
				}
			}
			rawRollups.put(id, sum);
		}
		return sum;
	}

	private void appendTreeRows(
			AccountingAccount node,
			int depth,
			Map<UUID, List<AccountingAccount>> childrenByParent,
			Map<UUID, BigDecimal> rawBalances,
			Map<UUID, BigDecimal> rawRollups,
			List<AccountTreeRow> out) {
		UUID id = node.getId();
		List<AccountingAccount> children = id != null ? childrenByParent.get(id) : null;
		boolean hasChildren = children != null && !children.isEmpty();

		BigDecimal directRaw = id != null ? rawBalances.getOrDefault(id, BigDecimal.ZERO) : BigDecimal.ZERO;
		BigDecimal rollupRaw = id != null ? rawRollups.getOrDefault(id, BigDecimal.ZERO) : BigDecimal.ZERO;

		out.add(new AccountTreeRow(
				node,
				depth,
				hasChildren,
				toDisplayBalance(node.getAccountType(), directRaw),
				toDisplayBalance(node.getAccountType(), rollupRaw)));

		if (children != null) {
			for (AccountingAccount child : children) {
				appendTreeRows(child, depth + 1, childrenByParent, rawBalances, rawRollups, out);
			}
		}
	}

	private static int rootTypeOrder(AccountType type) {
		return switch (type) {
			case ASSET, BANK, CASH -> 1;
			case LIABILITY, CREDIT -> 2;
			case INCOME -> 3;
			case EXPENSE -> 4;
			case EQUITY -> 5;
		};
	}

	private static @Nullable String blankToNull(@Nullable String value) {
		return (value == null || value.isBlank()) ? null : value.trim();
	}
}
