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
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingSplitRepository;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.AccountingTransactionRepository;

@Service
public class AccountingService {

	public record SplitInput(UUID accountId, BigDecimal amount, @Nullable String memo) {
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
			LocalDate entryDate,
			@Nullable String num,
			String description,
			String counterAccount,
			@Nullable String memo,
			BigDecimal splitDelta,
			BigDecimal runningBalance,
			int splitCount) {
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

	public AccountingService(
			AccountingAccountRepository accountRepo,
			AccountingTransactionRepository transactionRepo,
			AccountingSplitRepository splitRepo) {
		this.accountRepo = accountRepo;
		this.transactionRepo = transactionRepo;
		this.splitRepo = splitRepo;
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
			fullName = parent.getFullName() + ":" + cleanName;
		}

		if (accountRepo.findByFullNameIgnoreCase(fullName).isPresent()) {
			throw new IllegalArgumentException("An account with path '" + fullName + "' already exists.");
		}

		AccountingAccount account = new AccountingAccount();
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
			sum = sum.add(scaledAmount);
			tx.addSplit(new AccountingSplit(account, scaledAmount, blankToNull(si.memo())));
		}

		if (sum.compareTo(BigDecimal.ZERO) != 0) {
			throw new IllegalArgumentException(
					"Transaction is unbalanced by " + sum.toPlainString() + " EUR (splits must sum to 0.00).");
		}

		return transactionRepo.save(tx);
	}

	@Transactional
	public void deleteTransaction(UUID transactionId) {
		if (!transactionRepo.existsById(transactionId)) {
			throw new IllegalArgumentException("Transaction not found: " + transactionId);
		}
		transactionRepo.deleteById(transactionId);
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

	public List<AccountTreeRow> getAccountTreeRows() {
		List<AccountingAccount> all = accountRepo.findAllByOrderByFullNameAsc();
		Map<UUID, BigDecimal> rawBalances = getRawBalancesByAccount();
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
		List<AccountingAccount> all = accountRepo.findAll();
		Map<UUID, BigDecimal> allTimeRaw = getRawBalancesByAccount();

		LocalDate today = LocalDate.now(TimeZoneConfig.getZoneId());
		LocalDate monthStart = today.withDayOfMonth(1);
		Map<UUID, BigDecimal> monthRaw = getRawBalancesByAccountBetween(monthStart, today);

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
				transactionRepo.count());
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
							tx.getEntryDate(),
							tx.getNum(),
							tx.getDescription(),
							counter,
							sp.getMemo(),
							delta,
							running,
							splits.size()));
				}
			}
		}

		Collections.reverse(rows);
		return rows;
	}

	public AccountingAccount resolveAccountByIdOrFullName(@Nullable String accountIdStr, @Nullable String fullName) {
		if (accountIdStr != null && !accountIdStr.isBlank()) {
			UUID id = UUID.fromString(accountIdStr.trim());
			return accountRepo.findById(id)
					.orElseThrow(() -> new IllegalArgumentException("Account not found with ID: " + accountIdStr));
		}
		if (fullName != null && !fullName.isBlank()) {
			String needle = fullName.trim();
			return accountRepo.findByFullNameIgnoreCase(needle)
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
