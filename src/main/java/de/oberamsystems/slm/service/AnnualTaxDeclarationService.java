package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.TaxAnlageCode;
import de.oberamsystems.slm.model.TaxDeclaration;
import de.oberamsystems.slm.model.TaxDeclarationRepository;
import de.oberamsystems.slm.model.TaxFilingStatus;
import de.oberamsystems.slm.model.TaxItem;
import de.oberamsystems.slm.model.TaxItemDirection;
import de.oberamsystems.slm.model.TaxItemRepository;
import de.oberamsystems.slm.model.TaxYearParameters;
import de.oberamsystems.slm.service.PayrollTaxService.PayrollBreakdown;
import de.oberamsystems.slm.service.PayrollTaxService.TaxSummaryReport;
import de.oberamsystems.slm.service.tax.TaxAnlageCalculator;
import de.oberamsystems.slm.service.tax.TaxAnlageCalculator.AnlageCalculationResult;
import de.oberamsystems.slm.service.tax.TaxAnlageCalculator.TaxDeclarationContext;
import de.oberamsystems.slm.util.SalaryTimeRange;

@Service
public class AnnualTaxDeclarationService {

	private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
	private static final BigDecimal TWO = BigDecimal.valueOf(2);
	private static final BigDecimal SOLI_MILDERUNG = new BigDecimal("0.119");

	private final TaxDeclarationRepository declarationRepo;
	private final TaxItemRepository taxItemRepo;
	private final PayrollTaxService payrollTaxService;
	private final TaxItemService taxItemService;
	private final List<TaxAnlageCalculator> anlageCalculators;

	public AnnualTaxDeclarationService(
			TaxDeclarationRepository declarationRepo,
			TaxItemRepository taxItemRepo,
			PayrollTaxService payrollTaxService,
			TaxItemService taxItemService,
			List<TaxAnlageCalculator> anlageCalculators) {
		this.declarationRepo = declarationRepo;
		this.taxItemRepo = taxItemRepo;
		this.payrollTaxService = payrollTaxService;
		this.taxItemService = taxItemService;
		this.anlageCalculators = anlageCalculators.stream()
				.sorted(Comparator.comparingInt(TaxAnlageCalculator::getSortOrder))
				.toList();
	}

	public record AnnualTaxResult(
			int taxYear,
			TaxDeclaration declaration,
			TaxYearParameters yearParams,
			BigDecimal summeDerEinkuenfte,
			BigDecimal totalDeductionsFromGdE,
			BigDecimal zuVersteuerndesEinkommen,
			BigDecimal baseEinkommensteuer,
			BigDecimal kapTaxApplied,
			boolean kapGuenstigerpruefungApplied,
			boolean kinderfreibetragApplied,
			boolean riesterGuenstigerpruefungApplied,
			BigDecimal directTaxCredits,
			BigDecimal festgesetzteESt,
			BigDecimal solidariteatszuschlag,
			BigDecimal kirchensteuer,
			BigDecimal totalAnnualTaxLiability,
			BigDecimal totalWithheldTaxes,
			BigDecimal estimatedBalance, // negative = refund (Erstattung), positive = due (Nachzahlung)
			List<AnlageCalculationResult> anlageResults) {

		public boolean isRefund() {
			return estimatedBalance.compareTo(BigDecimal.ZERO) < 0;
		}

		public BigDecimal getRefundOrDueAbs() {
			return estimatedBalance.abs();
		}
	}

	public TaxDeclaration getOrCreateDeclaration(int taxYear) {
		return declarationRepo.findById(taxYear).orElseGet(() -> TaxDeclaration.defaultForYear(taxYear));
	}

	@Transactional
	public TaxDeclaration saveDeclaration(TaxDeclaration declaration) {
		return declarationRepo.saveAndFlush(declaration);
	}

	public AnnualTaxResult calculateForYear(int taxYear) {
		TaxDeclaration declaration = getOrCreateDeclaration(taxYear);
		List<TaxItem> items = taxItemRepo.findByTaxYearOrderByEntryDateDesc(taxYear);
		TaxYearParameters params = payrollTaxService.getParametersForYear(taxYear);
		return calculate(declaration, items, params);
	}

	/**
	 * Pure calculation method (unit-testable without DB) orchestrating all registered TaxAnlageCalculator beans.
	 */
	public AnnualTaxResult calculate(TaxDeclaration declaration, List<TaxItem> items, TaxYearParameters params) {
		List<AnlageCalculationResult> results = new ArrayList<>();

		// Pass 1: Income-producing Anlagen (sortOrder < 30: N, R, V) to establish GdE (supports rental loss offset)
		BigDecimal summeEinkuenfte = ZERO;
		for (TaxAnlageCalculator calc : anlageCalculators) {
			if (calc.getSortOrder() < 30) {
				AnlageCalculationResult r = calc.calculate(
						new TaxDeclarationContext(declaration.getTaxYear(), declaration, params, items, summeEinkuenfte));
				results.add(r);
				summeEinkuenfte = summeEinkuenfte.add(r.taxableIncomeDelta());
			}
		}
		BigDecimal gde = summeEinkuenfte.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

		// Pass 2: Deduction & Capital Anlagen (sortOrder >= 30) with known GdE
		BigDecimal totalDeductions = ZERO;
		BigDecimal riesterCandidateDeduction = ZERO;
		BigDecimal directCredits = ZERO;
		BigDecimal kapTaxableBase = ZERO;
		BigDecimal kapFlatTax25 = ZERO;

		for (TaxAnlageCalculator calc : anlageCalculators) {
			if (calc.getSortOrder() >= 30) {
				AnlageCalculationResult r = calc.calculate(
						new TaxDeclarationContext(declaration.getTaxYear(), declaration, params, items, gde));
				results.add(r);
				summeEinkuenfte = summeEinkuenfte.add(r.taxableIncomeDelta());
				if (calc.getAnlageCode() == TaxAnlageCode.AV) {
					riesterCandidateDeduction = riesterCandidateDeduction.add(r.deductionFromGdEDelta());
				} else {
					totalDeductions = totalDeductions.add(r.deductionFromGdEDelta());
				}
				directCredits = directCredits.add(r.directTaxCreditDelta());
				kapTaxableBase = kapTaxableBase.add(r.kapTaxableBase());
				kapFlatTax25 = kapFlatTax25.add(r.kapFlatTax25());
			}
		}

		boolean isJoint = declaration.getFilingStatus() == TaxFilingStatus.MARRIED_JOINT;
		BigDecimal zvE = gde.subtract(totalDeductions).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
		BigDecimal baseEst = computeESt(zvE, isJoint, params);

		// Anlage AV Riester Günstigerprüfung (§ 10a EStG)
		boolean riesterApplied = false;
		BigDecimal riesterAddBack = ZERO;
		if (riesterCandidateDeduction.signum() > 0) {
			BigDecimal zulage = declaration.getRiesterZulageReceived().max(BigDecimal.ZERO);
			BigDecimal zvEWithRiester = zvE.subtract(riesterCandidateDeduction).max(BigDecimal.ZERO);
			BigDecimal estWithRiester = computeESt(zvEWithRiester, isJoint, params);
			BigDecimal estSavings = baseEst.subtract(estWithRiester);
			if (estSavings.compareTo(zulage) > 0) {
				riesterApplied = true;
				totalDeductions = totalDeductions.add(riesterCandidateDeduction);
				zvE = zvEWithRiester.setScale(2, RoundingMode.HALF_UP);
				baseEst = estWithRiester;
				riesterAddBack = zulage.setScale(2, RoundingMode.HALF_UP);
			}
		}

		// Anlage Kind Günstigerprüfung (§ 31 EStG: Kinderfreibetrag + BEA vs. Kindergeld)
		boolean kinderfreibetragApplied = false;
		BigDecimal kindergeldAddBack = ZERO;
		if (declaration.getChildrenCount() > 0) {
			BigDecimal perChildFreibetrag = declaration.getTaxYear() <= 2025
					? new BigDecimal("9600.00")
					: new BigDecimal("9756.00");
			BigDecimal totalKinderfreibetrag = perChildFreibetrag
					.multiply(BigDecimal.valueOf(declaration.getChildrenCount()));
			BigDecimal monthlyKg = declaration.getTaxYear() <= 2025
					? new BigDecimal("255.00")
					: new BigDecimal("259.00");
			BigDecimal effectiveKindergeld = declaration.getKindergeldReceived().signum() > 0
					? declaration.getKindergeldReceived()
					: monthlyKg.multiply(BigDecimal.valueOf(12L * declaration.getChildrenCount()));

			BigDecimal zvEWithKf = zvE.subtract(totalKinderfreibetrag).max(BigDecimal.ZERO);
			BigDecimal estWithKf = computeESt(zvEWithKf, isJoint, params);
			BigDecimal estSavings = baseEst.subtract(estWithKf);
			if (estSavings.compareTo(effectiveKindergeld) > 0) {
				kinderfreibetragApplied = true;
				totalDeductions = totalDeductions.add(totalKinderfreibetrag);
				zvE = zvEWithKf.setScale(2, RoundingMode.HALF_UP);
				baseEst = estWithKf;
				kindergeldAddBack = effectiveKindergeld.setScale(2, RoundingMode.HALF_UP);
			}
		}

		// Anlage KAP Günstigerprüfung: compare Abgeltungsteuer 25% vs. progressive tariff on (zvE + taxableKap)
		BigDecimal kapTaxApplied = ZERO;
		boolean kapGuenstiger = false;
		if (kapTaxableBase.signum() > 0) {
			BigDecimal estWithKap = computeESt(zvE.add(kapTaxableBase), isJoint, params);
			BigDecimal marginalKapTax = estWithKap.subtract(baseEst).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
			if (marginalKapTax.compareTo(kapFlatTax25) < 0) {
				kapTaxApplied = marginalKapTax;
				kapGuenstiger = true;
			} else {
				kapTaxApplied = kapFlatTax25;
			}
		}

		BigDecimal festgesetzteEst = baseEst
				.add(kapTaxApplied)
				.add(riesterAddBack)
				.add(kindergeldAddBack)
				.subtract(directCredits)
				.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

		// Solidaritätszuschlag
		BigDecimal freigrenze = isJoint
				? params.getSoliFreigrenzeSingle().multiply(TWO)
				: params.getSoliFreigrenzeSingle();
		BigDecimal soli = ZERO;
		if (festgesetzteEst.compareTo(freigrenze) > 0) {
			BigDecimal fullSoli = festgesetzteEst.multiply(params.getSoliRatePct()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
			BigDecimal mildSoli = festgesetzteEst.subtract(freigrenze).multiply(SOLI_MILDERUNG).setScale(2, RoundingMode.HALF_UP);
			soli = fullSoli.min(mildSoli);
		}

		// Kirchensteuer
		BigDecimal kist = ZERO;
		if (declaration.isChurchTax() && festgesetzteEst.signum() > 0) {
			String st = declaration.getFederalState().trim().toUpperCase(Locale.ROOT);
			BigDecimal rate = ("BY".equals(st) || "BW".equals(st))
					? params.getKistRateLowPct()
					: params.getKistRateHighPct();
			kist = festgesetzteEst.multiply(rate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
		}

		BigDecimal totalLiability = festgesetzteEst.add(soli).add(kist).setScale(2, RoundingMode.HALF_UP);
		BigDecimal totalWithheld = declaration.getLohnsteuerWithheld()
				.add(declaration.getSoliWithheld())
				.add(declaration.getKistWithheld())
				.add(declaration.getKapTaxWithheld())
				.setScale(2, RoundingMode.HALF_UP);
		BigDecimal balance = totalLiability.subtract(totalWithheld).setScale(2, RoundingMode.HALF_UP);

		return new AnnualTaxResult(
				declaration.getTaxYear(),
				declaration,
				params,
				summeEinkuenfte.setScale(2, RoundingMode.HALF_UP),
				totalDeductions.setScale(2, RoundingMode.HALF_UP),
				zvE,
				baseEst.setScale(2, RoundingMode.HALF_UP),
				kapTaxApplied.setScale(2, RoundingMode.HALF_UP),
				kapGuenstiger,
				kinderfreibetragApplied,
				riesterApplied,
				directCredits.setScale(2, RoundingMode.HALF_UP),
				festgesetzteEst,
				soli,
				kist,
				totalLiability,
				totalWithheld,
				balance,
				results);
	}

	@Transactional
	public TaxDeclaration importFromPayroll(int taxYear) {
		ZonedDateTime refDate = ZonedDateTime.of(taxYear, 12, 31, 23, 0, 0, 0, TimeZoneConfig.getZoneId());
		TaxSummaryReport payroll = payrollTaxService.calculateTaxSummary(SalaryTimeRange.THIS_YEAR, null, refDate);

		TaxDeclaration decl = getOrCreateDeclaration(taxYear);
		BigDecimal lst = ZERO;
		BigDecimal soli = ZERO;
		BigDecimal kist = ZERO;
		BigDecimal rv = ZERO;
		BigDecimal av = ZERO;
		BigDecimal kv = ZERO;
		BigDecimal pv = ZERO;

		for (PayrollBreakdown bd : payroll.contractBreakdowns()) {
			lst = lst.add(bd.lohnsteuer());
			soli = soli.add(bd.solidariteatszuschlag());
			kist = kist.add(bd.kirchensteuer());
			rv = rv.add(bd.rvEmployee());
			av = av.add(bd.avEmployee());
			kv = kv.add(bd.kvEmployee());
			pv = pv.add(bd.pvEmployee());
		}
		kv = kv.add(payroll.totalSelfPaidStudentKvPv());

		decl.setLohnsteuerWithheld(lst.setScale(2, RoundingMode.HALF_UP));
		decl.setSoliWithheld(soli.setScale(2, RoundingMode.HALF_UP));
		decl.setKistWithheld(kist.setScale(2, RoundingMode.HALF_UP));
		decl = declarationRepo.saveAndFlush(decl);

		LocalDate yearEnd = LocalDate.of(taxYear, 12, 31);
		if (payroll.totalGross().signum() > 0) {
			taxItemService.createManualItem(TaxItemDirection.INCOME, yearEnd, payroll.totalGross(),
					new BigDecimal("100.00"), "LOHNSTEUERBESCHEINIGUNG",
					"Imported Annual Gross Salary (" + taxYear + ")", "Imported from PayrollTaxService");
		}
		if (rv.signum() > 0) {
			taxItemService.createManualItem(TaxItemDirection.EXPENSE, yearEnd, rv,
					new BigDecimal("100.00"), "RV_BEITRAG",
					"Imported Employee RV Contributions (" + taxYear + ")", "Imported from PayrollTaxService");
		}
		if (kv.signum() > 0) {
			taxItemService.createManualItem(TaxItemDirection.EXPENSE, yearEnd, kv,
					new BigDecimal("100.00"), "BASIS_KV",
					"Imported Employee KV Contributions (" + taxYear + ")", "Imported from PayrollTaxService");
		}
		if (pv.signum() > 0) {
			taxItemService.createManualItem(TaxItemDirection.EXPENSE, yearEnd, pv,
					new BigDecimal("100.00"), "BASIS_PV",
					"Imported Employee PV Contributions (" + taxYear + ")", "Imported from PayrollTaxService");
		}
		if (av.signum() > 0) {
			taxItemService.createManualItem(TaxItemDirection.EXPENSE, yearEnd, av,
					new BigDecimal("100.00"), "AV_BEITRAG",
					"Imported Employee AV Contributions (" + taxYear + ")", "Imported from PayrollTaxService");
		}
		return decl;
	}

	private BigDecimal computeESt(BigDecimal zvE, boolean isJoint, TaxYearParameters params) {
		if (isJoint) {
			return payrollTaxService.computeAnnualESt(zvE.divide(TWO, 2, RoundingMode.FLOOR), params).multiply(TWO);
		}
		return payrollTaxService.computeAnnualESt(zvE, params);
	}
}
