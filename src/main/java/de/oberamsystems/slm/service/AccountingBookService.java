package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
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
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingBookRepository;
import de.oberamsystems.slm.model.AccountingScheduledTx;
import de.oberamsystems.slm.model.AccountingScheduledTxRepository;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingSplitRepository;
import de.oberamsystems.slm.model.AccountingTemplate;
import de.oberamsystems.slm.model.AccountingTemplateLine;
import de.oberamsystems.slm.model.AccountingTemplateRepository;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.AccountingTransactionRepository;
import de.oberamsystems.slm.model.Contract;
import de.oberamsystems.slm.model.ContractRepository;

@Service
public class AccountingBookService {

	public record CarryForwardLine(
			UUID accountId,
			String accountFullName,
			AccountType accountType,
			String currency,
			BigDecimal rawEndingBalance,
			BigDecimal displayEndingBalance) {
	}

	public record RolloverPreview(
			int sourceYear,
			int targetYear,
			boolean targetAlreadyExists,
			boolean sourceClosed,
			int accountsToCopy,
			int templatesToCopy,
			int schedulesToCopy,
			@Nullable UUID defaultOpeningEquityId,
			@Nullable String defaultOpeningEquityFullName,
			List<CarryForwardLine> carryForwardLines,
			BigDecimal openingEquityDisplayBalance) {
	}

	public record RolloverResult(
			int sourceYear,
			int targetYear,
			int accountsCopied,
			int openingBalancesCarried,
			int templatesCopied,
			int schedulesCopied,
			int contractsRelinked) {
	}

	private final AccountingBookRepository bookRepo;
	private final AccountingAccountRepository accountRepo;
	private final AccountingTransactionRepository transactionRepo;
	private final AccountingSplitRepository splitRepo;
	private final AccountingTemplateRepository templateRepo;
	private final AccountingScheduledTxRepository scheduledRepo;
	private final ContractRepository contractRepo;

	public AccountingBookService(
			AccountingBookRepository bookRepo,
			AccountingAccountRepository accountRepo,
			AccountingTransactionRepository transactionRepo,
			AccountingSplitRepository splitRepo,
			AccountingTemplateRepository templateRepo,
			AccountingScheduledTxRepository scheduledRepo,
			ContractRepository contractRepo) {
		this.bookRepo = bookRepo;
		this.accountRepo = accountRepo;
		this.transactionRepo = transactionRepo;
		this.splitRepo = splitRepo;
		this.templateRepo = templateRepo;
		this.scheduledRepo = scheduledRepo;
		this.contractRepo = contractRepo;
	}

	public List<AccountingBook> listBooks() {
		return bookRepo.findAllByOrderByFiscalYearDesc();
	}

	@Transactional
	public AccountingBook getOrCreateDefaultBook() {
		return bookRepo.findFirstByClosedFalseOrderByFiscalYearDesc()
				.or(() -> bookRepo.findFirstByOrderByFiscalYearDesc())
				.orElseGet(() -> {
					int currentYear = LocalDate.now(TimeZoneConfig.getZoneId()).getYear();
					return bookRepo.save(new AccountingBook(currentYear));
				});
	}

	@Transactional
	public AccountingBook resolveBook(@Nullable Integer fiscalYear) {
		if (fiscalYear == null) {
			return getOrCreateDefaultBook();
		}
		return bookRepo.findByFiscalYear(fiscalYear)
				.orElseThrow(() -> new IllegalArgumentException("Fiscal year book not found: " + fiscalYear));
	}

	@Transactional
	public AccountingBook createEmptyBook(int fiscalYear, @Nullable String notes) {
		if (fiscalYear < 1970 || fiscalYear > 2100) {
			throw new IllegalArgumentException("Fiscal year must be between 1970 and 2100.");
		}
		if (bookRepo.findByFiscalYear(fiscalYear).isPresent()) {
			throw new IllegalArgumentException("Fiscal year " + fiscalYear + " already exists.");
		}
		AccountingBook book = new AccountingBook(fiscalYear);
		book.setNotes(notes != null && !notes.isBlank() ? notes.trim() : null);
		return bookRepo.save(book);
	}

	@Transactional
	public AccountingBook reopenBook(int fiscalYear) {
		AccountingBook book = resolveBook(fiscalYear);
		book.setClosed(false);
		book.setClosedAt(null);
		return bookRepo.save(book);
	}

	public void assertOpen(AccountingBook book) {
		if (book.isClosed()) {
			throw new IllegalStateException(
					"Fiscal year " + book.getFiscalYear() + " is closed and read-only.");
		}
	}

	public RolloverPreview previewRollover(int sourceYear) {
		AccountingBook sourceBook = resolveBook(sourceYear);
		UUID sourceBookId = Objects.requireNonNull(sourceBook.getId());
		int targetYear = sourceYear + 1;
		boolean targetExists = bookRepo.findByFiscalYear(targetYear).isPresent();

		List<AccountingAccount> allAccounts = accountRepo.findByBookIdOrderByFullNameAsc(sourceBookId);
		AccountingAccount openingEquity = findDefaultOpeningEquity(allAccounts);
		UUID openingEquityId = openingEquity != null ? openingEquity.getId() : null;

		Map<UUID, BigDecimal> rawBalances = getRawBalancesForBook(sourceBookId);
		List<CarryForwardLine> lines = new ArrayList<>();
		BigDecimal carryRawSum = BigDecimal.ZERO;

		for (AccountingAccount acc : allAccounts) {
			if (acc.isPlaceholder()) {
				continue;
			}
			if (acc.getAccountType() == AccountType.INCOME || acc.getAccountType() == AccountType.EXPENSE) {
				continue;
			}
			UUID accId = Objects.requireNonNull(acc.getId());
			if (accId.equals(openingEquityId)) {
				continue;
			}
			BigDecimal raw = rawBalances.getOrDefault(accId, BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
			if (raw.compareTo(BigDecimal.ZERO) == 0) {
				continue;
			}
			BigDecimal display = AccountingService.toDisplayBalance(acc.getAccountType(), raw);
			carryRawSum = carryRawSum.add(raw);
			lines.add(new CarryForwardLine(
					accId,
					acc.getFullName(),
					acc.getAccountType(),
					acc.getCurrency(),
					raw,
					display));
		}

		lines.sort(Comparator.comparing(CarryForwardLine::accountFullName, String.CASE_INSENSITIVE_ORDER));

		BigDecimal openingEquityRaw = carryRawSum.negate().setScale(2, RoundingMode.HALF_UP);
		BigDecimal openingEquityDisplay = AccountingService.toDisplayBalance(AccountType.EQUITY, openingEquityRaw);

		int templatesCount = templateRepo.findByBookIdWithLinesOrderByNameAsc(sourceBookId).size();
		int activeSchedulesCount = (int) scheduledRepo.findByTemplateBookIdOrderByNextRunDateAsc(sourceBookId).stream()
				.filter(AccountingScheduledTx::isActive)
				.count();

		return new RolloverPreview(
				sourceYear,
				targetYear,
				targetExists,
				sourceBook.isClosed(),
				allAccounts.size(),
				templatesCount,
				activeSchedulesCount,
				openingEquityId,
				openingEquity != null ? openingEquity.getFullName() : null,
				lines,
				openingEquityDisplay);
	}

	@Transactional
	public RolloverResult closeAndOpenNextYear(
			int sourceYear,
			@Nullable UUID openingEquityAccountId,
			boolean postClosingEntry) {

		AccountingBook sourceBook = resolveBook(sourceYear);
		UUID sourceBookId = Objects.requireNonNull(sourceBook.getId());
		int targetYear = sourceYear + 1;

		if (bookRepo.findByFiscalYear(targetYear).isPresent()) {
			throw new IllegalStateException("Fiscal year " + targetYear + " already exists.");
		}

		List<AccountingAccount> sourceAccounts = accountRepo.findByBookIdOrderByFullNameAsc(sourceBookId);
		if (sourceAccounts.isEmpty()) {
			throw new IllegalStateException("Fiscal year " + sourceYear + " has no accounts to roll over.");
		}

		AccountingAccount openingEquity;
		if (openingEquityAccountId != null) {
			openingEquity = accountRepo.findById(openingEquityAccountId)
					.orElseThrow(() -> new IllegalArgumentException("Opening equity account not found: " + openingEquityAccountId));
			if (!sourceBookId.equals(openingEquity.getBook().getId())) {
				throw new IllegalArgumentException("Opening equity account does not belong to fiscal year " + sourceYear + ".");
			}
			if (openingEquity.getAccountType() != AccountType.EQUITY || openingEquity.isPlaceholder()) {
				throw new IllegalArgumentException("Opening equity account must be a postable EQUITY account.");
			}
		} else {
			openingEquity = findDefaultOpeningEquity(sourceAccounts);
			if (openingEquity == null) {
				throw new IllegalStateException(
						"No postable EQUITY account (e.g. 'Anfangsbestand') found in fiscal year " + sourceYear + ".");
			}
		}

		// 1. Optionally post Year-End Closing Entry in sourceYear (if still open and has non-zero Income/Expense)
		if (postClosingEntry && !sourceBook.isClosed()) {
			postClosingEntryIfNeeded(sourceBook, sourceAccounts, openingEquity);
		}

		// 2. Compute final ending balances of sourceYear before locking
		Map<UUID, BigDecimal> sourceRawBalances = getRawBalancesForBook(sourceBookId);

		// 3. Lock / Close sourceBook
		sourceBook.setClosed(true);
		sourceBook.setClosedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
		bookRepo.save(sourceBook);

		// 4. Create targetYear book
		AccountingBook targetBook = bookRepo.save(new AccountingBook(targetYear));

		// 5. Topologically clone all accounts (preserving full hierarchy & metadata)
		Map<UUID, AccountingAccount> oldToNew = cloneAccounts(sourceAccounts, targetBook);
		accountRepo.flush();

		// 6. Post balanced Anfangsbestand opening entry on (targetYear)-01-01
		UUID openingEquityOldId = Objects.requireNonNull(openingEquity.getId());
		AccountingAccount newOpeningEquity = Objects.requireNonNull(oldToNew.get(openingEquityOldId));

		AccountingTransaction openingTx = new AccountingTransaction();
		openingTx.setBook(targetBook);
		openingTx.setEntryDate(LocalDate.of(targetYear, 1, 1));
		openingTx.setNum("OPEN-" + targetYear);
		openingTx.setDescription("Anfangsbestand " + targetYear);
		openingTx.setNotes("Automatic opening balances carried forward from fiscal year " + sourceYear);

		BigDecimal runningSum = BigDecimal.ZERO;
		int carriedCount = 0;

		for (AccountingAccount oldAcc : sourceAccounts) {
			if (oldAcc.isPlaceholder()) {
				continue;
			}
			if (oldAcc.getAccountType() == AccountType.INCOME || oldAcc.getAccountType() == AccountType.EXPENSE) {
				continue;
			}
			UUID oldId = Objects.requireNonNull(oldAcc.getId());
			if (oldId.equals(openingEquityOldId)) {
				continue;
			}
			BigDecimal endingRaw = sourceRawBalances.getOrDefault(oldId, BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
			if (endingRaw.compareTo(BigDecimal.ZERO) == 0) {
				continue;
			}
			AccountingAccount newAcc = Objects.requireNonNull(oldToNew.get(oldId));
			openingTx.addSplit(new AccountingSplit(newAcc, endingRaw, "Carry-forward from " + sourceYear));
			runningSum = runningSum.add(endingRaw);
			carriedCount++;
		}

		if (carriedCount > 0) {
			BigDecimal equityOffset = runningSum.negate().setScale(2, RoundingMode.HALF_UP);
			if (equityOffset.compareTo(BigDecimal.ZERO) != 0) {
				openingTx.addSplit(new AccountingSplit(newOpeningEquity, equityOffset, "Anfangsbestand " + targetYear));
			}
			if (openingTx.getSplits().size() >= 2) {
				transactionRepo.save(openingTx);
			}
		}

		// 7. Clone templates & active schedules into targetBook
		List<AccountingTemplate> sourceTemplates = templateRepo.findByBookIdWithLinesOrderByNameAsc(sourceBookId);
		Map<UUID, AccountingTemplate> oldToNewTemplate = new HashMap<>();
		for (AccountingTemplate oldTpl : sourceTemplates) {
			AccountingTemplate newTpl = new AccountingTemplate();
			newTpl.setBook(targetBook);
			newTpl.setName(oldTpl.getName());
			newTpl.setDefaultDescription(oldTpl.getDefaultDescription());
			newTpl.setNotes(oldTpl.getNotes());
			for (AccountingTemplateLine oldLine : oldTpl.getLines()) {
				AccountingAccount mappedAcc = oldToNew.get(oldLine.getAccount().getId());
				if (mappedAcc != null) {
					newTpl.addLine(new AccountingTemplateLine(
							mappedAcc,
							oldLine.getPercentage(),
							oldLine.getFixedAmount(),
							oldLine.getMemo()));
				}
			}
			if (newTpl.getLines().size() >= 2) {
				oldToNewTemplate.put(Objects.requireNonNull(oldTpl.getId()), templateRepo.save(newTpl));
			}
		}

		int schedulesCopied = 0;
		LocalDate targetStart = LocalDate.of(targetYear, 1, 1);
		for (AccountingScheduledTx oldSched : scheduledRepo.findByTemplateBookIdOrderByNextRunDateAsc(sourceBookId)) {
			if (!oldSched.isActive()) {
				continue;
			}
			AccountingTemplate mappedTpl = oldToNewTemplate.get(oldSched.getTemplate().getId());
			if (mappedTpl == null) {
				continue;
			}
			LocalDate nextRun = oldSched.getNextRunDate();
			while (nextRun.isBefore(targetStart)) {
				nextRun = oldSched.getFrequency().advance(nextRun);
			}
			if (oldSched.getEndDate() != null && nextRun.isAfter(oldSched.getEndDate())) {
				continue;
			}
			AccountingScheduledTx newSched = new AccountingScheduledTx();
			newSched.setName(oldSched.getName());
			newSched.setTemplate(mappedTpl);
			newSched.setAmount(oldSched.getAmount());
			newSched.setFrequency(oldSched.getFrequency());
			newSched.setNextRunDate(nextRun);
			newSched.setEndDate(oldSched.getEndDate());
			newSched.setActive(true);
			newSched.setAutoPost(oldSched.isAutoPost());
			scheduledRepo.save(newSched);
			schedulesCopied++;
		}

		int contractsRelinked = 0;
		if (!oldToNewTemplate.isEmpty()) {
			List<Contract> linkedContracts = contractRepo
					.findByIsActiveTrueAndAccountingTemplateIdIn(oldToNewTemplate.keySet());
			for (Contract contract : linkedContracts) {
				AccountingTemplate oldTpl = contract.getAccountingTemplate();
				if (oldTpl != null && oldTpl.getId() != null) {
					AccountingTemplate mappedTpl = oldToNewTemplate.get(oldTpl.getId());
					if (mappedTpl != null) {
						contract.setAccountingTemplate(mappedTpl);
						contractRepo.save(contract);
						contractsRelinked++;
					}
				}
			}
		}

		return new RolloverResult(
				sourceYear,
				targetYear,
				oldToNew.size(),
				carriedCount,
				oldToNewTemplate.size(),
				schedulesCopied,
				contractsRelinked);
	}

	private void postClosingEntryIfNeeded(
			AccountingBook sourceBook,
			List<AccountingAccount> sourceAccounts,
			AccountingAccount equityAccount) {
		UUID bookId = Objects.requireNonNull(sourceBook.getId());
		Map<UUID, BigDecimal> rawBalances = getRawBalancesForBook(bookId);

		AccountingTransaction closingTx = new AccountingTransaction();
		closingTx.setBook(sourceBook);
		closingTx.setEntryDate(LocalDate.of(sourceBook.getFiscalYear(), 12, 31));
		closingTx.setNum("CLOSE-" + sourceBook.getFiscalYear());
		closingTx.setDescription("Year-End Closing " + sourceBook.getFiscalYear());
		closingTx.setNotes("Automatic fiscal year-end closing entry");

		BigDecimal runningSum = BigDecimal.ZERO;
		for (AccountingAccount acc : sourceAccounts) {
			if (acc.isPlaceholder()) {
				continue;
			}
			if (acc.getAccountType() != AccountType.INCOME && acc.getAccountType() != AccountType.EXPENSE) {
				continue;
			}
			BigDecimal raw = rawBalances.getOrDefault(acc.getId(), BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
			if (raw.compareTo(BigDecimal.ZERO) == 0) {
				continue;
			}
			BigDecimal reverse = raw.negate();
			closingTx.addSplit(new AccountingSplit(acc, reverse, "Year-end close " + sourceBook.getFiscalYear()));
			runningSum = runningSum.add(reverse);
		}

		if (!closingTx.getSplits().isEmpty()) {
			BigDecimal equitySplit = runningSum.negate().setScale(2, RoundingMode.HALF_UP);
			if (equitySplit.compareTo(BigDecimal.ZERO) != 0) {
				closingTx.addSplit(new AccountingSplit(equityAccount, equitySplit, "Net result " + sourceBook.getFiscalYear()));
			}
			if (closingTx.getSplits().size() >= 2) {
				transactionRepo.save(closingTx);
				transactionRepo.flush();
			}
		}
	}

	private Map<UUID, AccountingAccount> cloneAccounts(
			List<AccountingAccount> sourceAccounts,
			AccountingBook targetBook) {
		Map<UUID, AccountingAccount> oldToNew = new HashMap<>();
		List<AccountingAccount> remaining = new ArrayList<>(sourceAccounts);
		int maxPasses = remaining.size() + 2;
		int pass = 0;

		while (!remaining.isEmpty() && pass < maxPasses) {
			pass++;
			List<AccountingAccount> nextRemaining = new ArrayList<>();
			for (AccountingAccount oldAcc : remaining) {
				AccountingAccount newParent = null;
				if (oldAcc.getParent() != null) {
					newParent = oldToNew.get(oldAcc.getParent().getId());
					if (newParent == null) {
						nextRemaining.add(oldAcc);
						continue;
					}
				}
				AccountingAccount copy = new AccountingAccount();
				copy.setBook(targetBook);
				copy.setParent(newParent);
				copy.setAccountType(oldAcc.getAccountType());
				copy.setName(oldAcc.getName());
				copy.setFullName(oldAcc.getFullName());
				copy.setCode(oldAcc.getCode());
				copy.setDescription(oldAcc.getDescription());
				copy.setColor(oldAcc.getColor());
				copy.setNotes(oldAcc.getNotes());
				copy.setCurrency(oldAcc.getCurrency());
				copy.setNamespace(oldAcc.getNamespace());
				copy.setHidden(oldAcc.isHidden());
				copy.setTaxRelated(oldAcc.isTaxRelated());
				copy.setPlaceholder(oldAcc.isPlaceholder());
				copy.setExcludeFromPurchases(oldAcc.isExcludeFromPurchases());
				oldToNew.put(Objects.requireNonNull(oldAcc.getId()), accountRepo.save(copy));
			}
			remaining = nextRemaining;
		}
		return oldToNew;
	}

	private Map<UUID, BigDecimal> getRawBalancesForBook(UUID bookId) {
		Map<UUID, BigDecimal> map = new HashMap<>();
		for (Object[] row : splitRepo.sumAmountsByAccountForBook(bookId)) {
			UUID accId = (UUID) row[0];
			BigDecimal amt = row[1] instanceof BigDecimal bd ? bd : new BigDecimal(row[1].toString());
			map.put(accId, amt.setScale(2, RoundingMode.HALF_UP));
		}
		return map;
	}

	private static @Nullable AccountingAccount findDefaultOpeningEquity(List<AccountingAccount> accounts) {
		for (AccountingAccount acc : accounts) {
			if (!acc.isPlaceholder() && acc.getAccountType() == AccountType.EQUITY) {
				String lower = acc.getFullName().toLowerCase(Locale.ROOT);
				if (lower.contains("anfangsbestand") || lower.contains("opening")) {
					return acc;
				}
			}
		}
		for (AccountingAccount acc : accounts) {
			if (!acc.isPlaceholder() && acc.getAccountType() == AccountType.EQUITY) {
				return acc;
			}
		}
		return null;
	}
}
