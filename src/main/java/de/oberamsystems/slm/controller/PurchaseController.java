package de.oberamsystems.slm.controller;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingSplitRepository;
import de.oberamsystems.slm.model.Purchase;
import de.oberamsystems.slm.model.PurchaseRepository;
import de.oberamsystems.slm.model.VendorRepository;
import de.oberamsystems.slm.service.AccountingBookService;

@Controller
public class PurchaseController {

	public static final BigDecimal DEFAULT_MIN_AMOUNT = new BigDecimal("100.00");

	Logger log = LoggerFactory.getLogger(PurchaseController.class);

	@Autowired
	private PurchaseRepository repo;

	@Autowired
	private VendorRepository vendorRepo;

	@Autowired
	private AccountingSplitRepository splitRepo;

	@Autowired
	private AccountingAccountRepository accountRepo;

	@Autowired
	private AccountingBookService accountingBookService;

	public String addPurchases(@Nullable Long id, Model model) {
		return addPurchases(id, null, null, null, false, model);
	}

	@GetMapping("/purchases")
	public String addPurchases(
			@RequestParam(required = false) @Nullable Long id,
			@RequestParam(required = false) @Nullable BigDecimal minAmount,
			@RequestParam(required = false) @Nullable String year,
			@RequestParam(required = false) @Nullable UUID accountId,
			@RequestParam(defaultValue = "false") boolean includeExcluded,
			Model model) {

		BigDecimal threshold = (minAmount != null) ? minAmount.setScale(2, RoundingMode.HALF_UP) : DEFAULT_MIN_AMOUNT;
		if (threshold.compareTo(BigDecimal.ZERO) < 0) {
			threshold = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
		}

		List<AccountingBook> books = List.of();
		String selectedYear = "all";
		UUID selectedBookId = null;
		List<AccountingAccount> expenseAccounts = List.of();
		List<AccountingSplit> expenseSplits = List.of();
		BigDecimal totalExpenses = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

		if (accountingBookService != null && splitRepo != null && accountRepo != null) {
			AccountingBook defaultBook = accountingBookService.getOrCreateDefaultBook();
			books = accountingBookService.listBooks();

			if (year == null || year.isBlank()) {
				selectedBookId = Objects.requireNonNull(defaultBook.getId());
				selectedYear = String.valueOf(defaultBook.getFiscalYear());
			} else if ("all".equalsIgnoreCase(year.trim())) {
				selectedBookId = null;
				selectedYear = "all";
			} else {
				try {
					int parsedYear = Integer.parseInt(year.trim());
					AccountingBook matched = books.stream()
							.filter(b -> b.getFiscalYear() == parsedYear)
							.findFirst()
							.orElse(defaultBook);
					selectedBookId = Objects.requireNonNull(matched.getId());
					selectedYear = String.valueOf(matched.getFiscalYear());
				} catch (NumberFormatException ex) {
					selectedBookId = Objects.requireNonNull(defaultBook.getId());
					selectedYear = String.valueOf(defaultBook.getFiscalYear());
				}
			}

			List<AccountingAccount> rawAccounts = (selectedBookId != null)
					? accountRepo.findByBookIdAndPlaceholderFalseOrderByFullNameAsc(selectedBookId)
					: accountRepo.findByPlaceholderFalseOrderByFullNameAsc();
			expenseAccounts = rawAccounts.stream()
					.filter(a -> a.getAccountType() == AccountType.EXPENSE)
					.sorted(Comparator.comparing(AccountingAccount::getFullName, String.CASE_INSENSITIVE_ORDER))
					.toList();

			// If the selected account does not belong to the currently selected book, reset it
			UUID effectiveAccountId = accountId;
			if (accountId != null && selectedBookId != null) {
				UUID finalBookId = selectedBookId;
				UUID requestedAccountId = accountId;
				boolean belongs = expenseAccounts.stream()
						.anyMatch(a -> requestedAccountId.equals(a.getId()) && finalBookId.equals(a.getBook().getId()));
				if (!belongs) {
					effectiveAccountId = null;
				}
			}

			expenseSplits = splitRepo.findExpenseSplitsAboveThreshold(
					threshold, selectedBookId, effectiveAccountId, includeExcluded);
			for (AccountingSplit split : expenseSplits) {
				totalExpenses = totalExpenses.add(split.getAmount());
			}
			totalExpenses = totalExpenses.setScale(2, RoundingMode.HALF_UP);
			model.addAttribute("selectedAccountId", effectiveAccountId);
		} else {
			model.addAttribute("selectedAccountId", null);
		}

		List<AccountingAccount> excludedExpenseAccounts = expenseAccounts.stream()
				.filter(AccountingAccount::isExcludeFromPurchases)
				.toList();

		// Legacy read-only purchases archive
		List<Purchase> legacyPurchases = repo.findAll(Sort.by(Sort.Direction.DESC, "purchaseDate"));
		float legacyTotalPrice = 0;
		for (Purchase p : legacyPurchases) {
			legacyTotalPrice = legacyTotalPrice + p.getPrice();
		}

		model.addAttribute("expenseSplits", expenseSplits);
		model.addAttribute("totalExpenses", totalExpenses);
		model.addAttribute("minAmount", threshold);
		model.addAttribute("selectedYear", selectedYear);
		model.addAttribute("books", books);
		model.addAttribute("expenseAccounts", expenseAccounts);
		model.addAttribute("excludedExpenseAccounts", excludedExpenseAccounts);
		model.addAttribute("includeExcluded", includeExcluded);

		// Legacy attributes preserved for read-only tab and backward compatibility
		model.addAttribute("purchases", legacyPurchases);
		model.addAttribute("totalPrice", legacyTotalPrice);
		Purchase p = new Purchase();
		p.setPurchaseDate(LocalDate.now(TimeZoneConfig.getZoneId()));
		model.addAttribute("purchase", p);
		model.addAttribute("vendors", vendorRepo.findAll(Sort.by(Sort.Direction.ASC, "name")));
		return "purchases";
	}

	@PostMapping("/purchases/excluded-accounts")
	@Transactional
	public String updateExcludedAccounts(
			@RequestParam(required = false) @Nullable List<UUID> excludedAccountIds,
			@RequestParam(defaultValue = "false") boolean syncAcrossYears,
			@RequestParam(required = false) @Nullable BigDecimal minAmount,
			@RequestParam(required = false) @Nullable String year,
			@RequestParam(required = false) @Nullable UUID accountId,
			@RequestParam(defaultValue = "false") boolean includeExcluded,
			RedirectAttributes redirectAttributes) {

		Set<UUID> selectedIds = (excludedAccountIds != null) ? new HashSet<>(excludedAccountIds) : Set.of();

		UUID scopedBookId = null;
		if (year != null && !year.isBlank() && !"all".equalsIgnoreCase(year.trim())) {
			try {
				int parsedYear = Integer.parseInt(year.trim());
				scopedBookId = accountingBookService.listBooks().stream()
						.filter(b -> b.getFiscalYear() == parsedYear)
						.map(AccountingBook::getId)
						.findFirst()
						.orElse(null);
			} catch (NumberFormatException ignored) {
				scopedBookId = Objects.requireNonNull(accountingBookService.getOrCreateDefaultBook().getId());
			}
		} else if (year == null || year.isBlank()) {
			scopedBookId = Objects.requireNonNull(accountingBookService.getOrCreateDefaultBook().getId());
		}

		List<AccountingAccount> scopedExpenseAccounts = (scopedBookId != null
				? accountRepo.findByBookIdAndPlaceholderFalseOrderByFullNameAsc(scopedBookId)
				: accountRepo.findByPlaceholderFalseOrderByFullNameAsc())
				.stream()
				.filter(a -> a.getAccountType() == AccountType.EXPENSE)
				.toList();

		Map<String, Boolean> exclusionByFullName = new HashMap<>();
		int excludedCount = 0;
		for (AccountingAccount acc : scopedExpenseAccounts) {
			boolean excluded = acc.getId() != null && selectedIds.contains(acc.getId());
			acc.setExcludeFromPurchases(excluded);
			accountRepo.save(acc);
			if (excluded) {
				excludedCount++;
			}
			exclusionByFullName.put(acc.getFullName().toLowerCase(Locale.ROOT), excluded);
		}

		if (syncAcrossYears && scopedBookId != null && !exclusionByFullName.isEmpty()) {
			List<AccountingAccount> allExpenseAccounts = accountRepo.findByPlaceholderFalseOrderByFullNameAsc().stream()
					.filter(a -> a.getAccountType() == AccountType.EXPENSE)
					.toList();
			for (AccountingAccount acc : allExpenseAccounts) {
				Boolean targetFlag = exclusionByFullName.get(acc.getFullName().toLowerCase(Locale.ROOT));
				if (targetFlag != null && acc.isExcludeFromPurchases() != targetFlag) {
					acc.setExcludeFromPurchases(targetFlag);
					accountRepo.save(acc);
				}
			}
		}

		redirectAttributes.addFlashAttribute("successMessage",
				"Updated excluded accounts (" + excludedCount + " excluded"
						+ (syncAcrossYears ? ", synced across fiscal years" : "") + ").");

		if (minAmount != null) {
			redirectAttributes.addAttribute("minAmount", minAmount.toPlainString());
		}
		if (year != null && !year.isBlank()) {
			redirectAttributes.addAttribute("year", year);
		}
		if (accountId != null) {
			redirectAttributes.addAttribute("accountId", accountId.toString());
		}
		if (includeExcluded) {
			redirectAttributes.addAttribute("includeExcluded", "true");
		}
		return "redirect:/purchases";
	}

	public String submitPurchases(Purchase tt, Model model) {
		return submitPurchases(tt, model, new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap());
	}

	@PostMapping("/purchases")
	public String submitPurchases(@ModelAttribute Purchase tt, Model model, RedirectAttributes redirectAttributes) {
		if (tt.getVendor() == null || tt.getVendor().getId() == null || !vendorRepo.existsById(tt.getVendor().getId())) {
			redirectAttributes.addFlashAttribute("errorMessage", "Vendor is required for purchase.");
			return "redirect:/purchases";
		}
		if (tt.getId() != null && (tt.getId() <= 0 || !repo.existsById(tt.getId()))) {
			tt.setId(null);
		}
		repo.save(tt);
		return "redirect:/purchases";
	}
}
