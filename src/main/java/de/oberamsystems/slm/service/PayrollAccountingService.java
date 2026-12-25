package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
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
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingSplitRepository;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.AccountingTransactionRepository;
import de.oberamsystems.slm.model.PayrollAccountMapping;
import de.oberamsystems.slm.model.PayrollAccountMappingRepository;
import de.oberamsystems.slm.service.AccountingService.SplitInput;
import de.oberamsystems.slm.service.PayrollTaxService.PayrollBreakdown;
import de.oberamsystems.slm.service.PayrollTaxService.TaxSummaryReport;
import de.oberamsystems.slm.util.SalaryTimeRange;

@Service
public class PayrollAccountingService {

	public enum PayrollComponent {
		NET_PAY("Net Payout (Bank)", "Aktiva:Barvermögen:Girokonto", false),
		REGULAR_GROSS("Regular Gross Salary", "Erträge:Gehalt:Gehalt", true),
		SPECIAL_GROSS("Special Payments (Einmalbezug)", "Erträge:Gehalt:Zulagen", true),
		LOHNSTEUER("Lohnsteuer (Income Tax)", "Aufwendungen:Steuern:Einkommensteuer", true),
		SOLI("Solidaritätszuschlag", "Aufwendungen:Steuern:Solidaritätszuschlag", true),
		KIRCHENSTEUER("Kirchensteuer", "Aufwendungen:Steuern:Sonstige", true),
		KV("Krankenversicherung (KV)", "Aufwendungen:Versicherungen:Krankenversicherung", true),
		PV("Pflegeversicherung (PV)", "Aufwendungen:Steuern:Pflegeversicherung", true),
		RV("Rentenversicherung (RV)", "Aufwendungen:Steuern:Rentenversicherung", true),
		AV("Arbeitslosenversicherung (AV)", "Aufwendungen:Steuern:Sozialabgaben", true),
		STUDENT_KV_PV("Self-Paid Student KV/PV", "Aufwendungen:Versicherungen:Krankenversicherung", true);

		private final String displayName;
		private final String defaultAccountFullName;
		private final boolean taxRelevantComponent;

		PayrollComponent(String displayName, String defaultAccountFullName, boolean taxRelevantComponent) {
			this.displayName = displayName;
			this.defaultAccountFullName = defaultAccountFullName;
			this.taxRelevantComponent = taxRelevantComponent;
		}

		public String getDisplayName() {
			return displayName;
		}

		public String getDefaultAccountFullName() {
			return defaultAccountFullName;
		}

		public boolean isTaxRelevantComponent() {
			return taxRelevantComponent;
		}

		public static PayrollComponent fromKey(String key) {
			return PayrollComponent.valueOf(key.trim().toUpperCase(Locale.ROOT));
		}
	}

	public record PayslipBookingResult(
			UUID payslipTransactionId,
			@Nullable UUID studentKvTransactionId,
			String txNum,
			YearMonth month,
			LocalDate entryDate,
			int splitsCreated,
			int taxRelevantSplitsMarked,
			BigDecimal totalGross,
			BigDecimal netPayroll,
			BigDecimal selfPaidStudentKvPv) {
	}

	private final PayrollAccountMappingRepository mappingRepo;
	private final PayrollTaxService payrollTaxService;
	private final AccountingBookService bookService;
	private final AccountingAccountRepository accountRepo;
	private final AccountingTransactionRepository txRepo;
	private final AccountingSplitRepository splitRepo;
	private final AccountingService accountingService;

	public PayrollAccountingService(
			PayrollAccountMappingRepository mappingRepo,
			PayrollTaxService payrollTaxService,
			AccountingBookService bookService,
			AccountingAccountRepository accountRepo,
			AccountingTransactionRepository txRepo,
			AccountingSplitRepository splitRepo,
			AccountingService accountingService) {
		this.mappingRepo = mappingRepo;
		this.payrollTaxService = payrollTaxService;
		this.bookService = bookService;
		this.accountRepo = accountRepo;
		this.txRepo = txRepo;
		this.splitRepo = splitRepo;
		this.accountingService = accountingService;
	}

	public Map<PayrollComponent, String> getMappingsMap() {
		Map<PayrollComponent, String> map = new EnumMap<>(PayrollComponent.class);
		for (PayrollComponent comp : PayrollComponent.values()) {
			map.put(comp, comp.getDefaultAccountFullName());
		}
		for (PayrollAccountMapping m : mappingRepo.findAll()) {
			try {
				PayrollComponent comp = PayrollComponent.fromKey(m.getComponentKey());
				map.put(comp, m.getAccountFullName());
			} catch (IllegalArgumentException ignored) {
				// Ignore unknown legacy keys
			}
		}
		return map;
	}

	@Transactional
	public PayrollAccountMapping saveMapping(PayrollComponent component, String accountFullName) {
		String clean = accountFullName.trim();
		if (clean.isEmpty()) {
			throw new IllegalArgumentException("Account full name is required for " + component.name());
		}
		PayrollAccountMapping mapping = mappingRepo.findById(component.name())
				.orElseGet(() -> new PayrollAccountMapping(component.name(), clean));
		mapping.setAccountFullName(clean);
		return mappingRepo.save(mapping);
	}

	public List<AccountingAccount> listPostableAccountsInActiveBook() {
		UUID bookId = Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId());
		return accountRepo.findByBookIdAndPlaceholderFalseOrderByFullNameAsc(bookId).stream()
				.sorted(Comparator.comparing(AccountingAccount::getFullName, String.CASE_INSENSITIVE_ORDER))
				.toList();
	}

	public static String buildPayrollTxNum(UUID contractId, YearMonth month) {
		String shortId = contractId.toString().substring(0, 8);
		return "PAYROLL-" + month + "-" + shortId;
	}

	public boolean isPayslipBooked(UUID contractId, YearMonth month) {
		try {
			AccountingBook book = bookService.resolveBook(month.getYear());
			UUID bookId = Objects.requireNonNull(book.getId());
			return txRepo.findFirstByBookIdAndNum(bookId, buildPayrollTxNum(contractId, month)).isPresent();
		} catch (Exception ex) {
			return false;
		}
	}

	@Transactional
	public PayslipBookingResult bookMonthlyPayslip(
			UUID contractId,
			YearMonth month,
			@Nullable LocalDate entryDateOverride,
			boolean markTaxRelevant,
			boolean bookSelfPaidStudentKvPv,
			boolean allowDuplicate) {

		ZonedDateTime anchor = month.atDay(15).atStartOfDay(TimeZoneConfig.getZoneId());
		TaxSummaryReport report = payrollTaxService.calculateTaxSummary(SalaryTimeRange.THIS_MONTH, contractId, anchor);
		PayrollBreakdown bd = report.contractBreakdowns().stream()
				.filter(b -> contractId.equals(b.contractId()))
				.findFirst()
				.orElseThrow(() -> new IllegalStateException(
						"No active payroll breakdown found for contract " + contractId + " in " + month + "."));

		if (bd.totalGross().compareTo(BigDecimal.ZERO) <= 0) {
			throw new IllegalStateException(
					"Gross salary for '" + bd.contractTitle() + "' in " + month + " is 0.00 €. Nothing to book.");
		}

		LocalDate effectiveDate = entryDateOverride != null ? entryDateOverride : month.atEndOfMonth();
		int targetYear = effectiveDate.getYear();
		AccountingBook book = bookService.resolveBook(targetYear);
		bookService.assertOpen(book);
		UUID bookId = Objects.requireNonNull(book.getId());

		String txNum = buildPayrollTxNum(contractId, month);
		if (!allowDuplicate && txRepo.findFirstByBookIdAndNum(bookId, txNum).isPresent()) {
			throw new IllegalStateException(
					"Payslip for '" + bd.contractTitle() + "' (" + month + ") is already booked in fiscal year "
							+ targetYear + " (ref " + txNum + ").");
		}

		Map<PayrollComponent, String> mappings = getMappingsMap();
		List<SplitInput> splits = new ArrayList<>();
		Set<UUID> taxRelevantAccountIds = new HashSet<>();

		// Credits (negative): Gross salary components
		addComponentSplit(splits, taxRelevantAccountIds, bookId, targetYear, mappings,
				PayrollComponent.REGULAR_GROSS, bd.regularGross().negate(), "Regular gross " + month);
		addComponentSplit(splits, taxRelevantAccountIds, bookId, targetYear, mappings,
				PayrollComponent.SPECIAL_GROSS, bd.specialPaymentGross().negate(), "Special payment " + month);

		// Debits (positive): Net payout + Taxes + Employee Social Insurance
		addComponentSplit(splits, taxRelevantAccountIds, bookId, targetYear, mappings,
				PayrollComponent.NET_PAY, bd.netPayroll(), "Net salary payout " + month);
		addComponentSplit(splits, taxRelevantAccountIds, bookId, targetYear, mappings,
				PayrollComponent.LOHNSTEUER, bd.lohnsteuer(), "Lohnsteuer " + month);
		addComponentSplit(splits, taxRelevantAccountIds, bookId, targetYear, mappings,
				PayrollComponent.SOLI, bd.solidariteatszuschlag(), "Solidaritätszuschlag " + month);
		addComponentSplit(splits, taxRelevantAccountIds, bookId, targetYear, mappings,
				PayrollComponent.KIRCHENSTEUER, bd.kirchensteuer(), "Kirchensteuer " + month);
		addComponentSplit(splits, taxRelevantAccountIds, bookId, targetYear, mappings,
				PayrollComponent.KV, bd.kvEmployee(), "KV employee share " + month);
		addComponentSplit(splits, taxRelevantAccountIds, bookId, targetYear, mappings,
				PayrollComponent.PV, bd.pvEmployee(), "PV employee share " + month);
		addComponentSplit(splits, taxRelevantAccountIds, bookId, targetYear, mappings,
				PayrollComponent.RV, bd.rvEmployee(), "RV employee share " + month);
		addComponentSplit(splits, taxRelevantAccountIds, bookId, targetYear, mappings,
				PayrollComponent.AV, bd.avEmployee(), "AV employee share " + month);

		// Defensive exact-zero check (in case of rounding edge cases, adjust NET_PAY by 1 cent if needed)
		BigDecimal sum = splits.stream().map(SplitInput::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
		if (sum.compareTo(BigDecimal.ZERO) != 0) {
			throw new IllegalStateException(
					"Payslip splits do not balance to zero (imbalance: " + sum + " €).");
		}

		String description = "Payslip " + month + " — " + bd.contractTitle() + " (" + bd.employerName() + ")";
		AccountingTransaction payslipTx = accountingService.recordTransaction(
				effectiveDate,
				description,
				txNum,
				"Auto-booked from /tax Brutto-Netto payroll (" + bd.employmentType().getDisplayName() + ")",
				splits);

		int markedCount = 0;
		if (markTaxRelevant) {
			UUID netPayAccountId = resolveMappedAccount(bookId, targetYear, mappings, PayrollComponent.NET_PAY).getId();
			for (AccountingSplit sp : payslipTx.getSplits()) {
				UUID accId = sp.getAccount().getId();
				if (accId != null && !accId.equals(netPayAccountId) && taxRelevantAccountIds.contains(accId)) {
					sp.setTaxRelevant(true);
					splitRepo.save(sp);
					markedCount++;
				}
			}
		}

		@Nullable UUID studentKvTxId = null;
		BigDecimal studentKv = bd.selfPaidStudentKvPv().setScale(2, RoundingMode.HALF_UP);
		if (bookSelfPaidStudentKvPv && studentKv.compareTo(BigDecimal.ZERO) > 0) {
			String stuNum = txNum + "-STUKV";
			if (allowDuplicate || txRepo.findFirstByBookIdAndNum(bookId, stuNum).isEmpty()) {
				AccountingAccount kvAcc = resolveMappedAccount(bookId, targetYear, mappings, PayrollComponent.STUDENT_KV_PV);
				AccountingAccount bankAcc = resolveMappedAccount(bookId, targetYear, mappings, PayrollComponent.NET_PAY);
				AccountingTransaction stuTx = accountingService.recordTransaction(
						effectiveDate,
						"Student KV/PV " + month + " — " + bd.insuranceProviderLabel(),
						stuNum,
						"Self-paid student health & care insurance",
						List.of(
								new SplitInput(Objects.requireNonNull(kvAcc.getId()), studentKv, "Student KV/PV " + month),
								new SplitInput(Objects.requireNonNull(bankAcc.getId()), studentKv.negate(), null)));
				studentKvTxId = stuTx.getId();
				if (markTaxRelevant) {
					for (AccountingSplit sp : stuTx.getSplits()) {
						if (Objects.equals(sp.getAccount().getId(), kvAcc.getId())) {
							sp.setTaxRelevant(true);
							splitRepo.save(sp);
							markedCount++;
						}
					}
				}
			}
		}

		return new PayslipBookingResult(
				Objects.requireNonNull(payslipTx.getId()),
				studentKvTxId,
				txNum,
				month,
				effectiveDate,
				payslipTx.getSplits().size(),
				markedCount,
				bd.totalGross(),
				bd.netPayroll(),
				studentKv);
	}

	private void addComponentSplit(
			List<SplitInput> splits,
			Set<UUID> taxRelevantAccountIds,
			UUID bookId,
			int targetYear,
			Map<PayrollComponent, String> mappings,
			PayrollComponent component,
			BigDecimal amount,
			String memo) {
		BigDecimal scaled = amount.setScale(2, RoundingMode.HALF_UP);
		if (scaled.compareTo(BigDecimal.ZERO) == 0) {
			return;
		}
		AccountingAccount acc = resolveMappedAccount(bookId, targetYear, mappings, component);
		UUID accId = Objects.requireNonNull(acc.getId());
		splits.add(new SplitInput(accId, scaled, memo));
		if (component.isTaxRelevantComponent()) {
			taxRelevantAccountIds.add(accId);
		}
	}

	private AccountingAccount resolveMappedAccount(
			UUID bookId,
			int targetYear,
			Map<PayrollComponent, String> mappings,
			PayrollComponent component) {
		String fullName = mappings.getOrDefault(component, component.getDefaultAccountFullName());
		AccountingAccount acc = accountRepo.findByBookIdAndFullNameIgnoreCase(bookId, fullName)
				.orElseThrow(() -> new IllegalStateException(
						"Mapped account '" + fullName + "' for payroll component " + component.name()
								+ " does not exist in fiscal year " + targetYear
								+ ". Create it in /accounting or update Accounting Mappings on /tax."));
		if (acc.isPlaceholder()) {
			throw new IllegalStateException("Mapped account '" + acc.getFullName() + "' is a placeholder.");
		}
		return acc;
	}
}
