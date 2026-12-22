package de.oberamsystems.slm.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import de.oberamsystems.slm.model.SalaryPeriodRepository;
import de.oberamsystems.slm.model.SpecialPaymentRepository;
import de.oberamsystems.slm.model.TaxAnlageCode;
import de.oberamsystems.slm.model.TaxDeclaration;
import de.oberamsystems.slm.model.TaxDeclarationRepository;
import de.oberamsystems.slm.model.TaxFilingStatus;
import de.oberamsystems.slm.model.TaxItem;
import de.oberamsystems.slm.model.TaxItemDirection;
import de.oberamsystems.slm.model.TaxItemRepository;
import de.oberamsystems.slm.model.TaxYearParameters;
import de.oberamsystems.slm.model.TaxYearParametersRepository;
import de.oberamsystems.slm.model.WorkingContractRepository;
import de.oberamsystems.slm.model.WorkingSessionRepository;
import de.oberamsystems.slm.service.AnnualTaxDeclarationService.AnnualTaxResult;
import de.oberamsystems.slm.service.tax.AnlageKapCalculator;
import de.oberamsystems.slm.service.tax.AnlageNCalculator;
import de.oberamsystems.slm.service.tax.AnlageVorsorgeaufwandCalculator;
import de.oberamsystems.slm.service.tax.SonderausgabenCalculator;

class AnnualTaxDeclarationServiceTest {

	private AnnualTaxDeclarationService service;
	private TaxYearParameters params2026;

	@BeforeEach
	void setUp() {
		PayrollTaxService payrollTaxService = new PayrollTaxService(
				mock(TaxYearParametersRepository.class),
				mock(WorkingContractRepository.class),
				mock(SalaryPeriodRepository.class),
				mock(WorkingSessionRepository.class),
				mock(SpecialPaymentRepository.class),
				mock(InsurancePeriodService.class));
		service = new AnnualTaxDeclarationService(
				mock(TaxDeclarationRepository.class),
				mock(TaxItemRepository.class),
				payrollTaxService,
				mock(TaxItemService.class),
				List.of(
						new AnlageNCalculator(),
						new SonderausgabenCalculator(),
						new AnlageVorsorgeaufwandCalculator(),
						new AnlageKapCalculator()));
		params2026 = TaxYearParameters.defaultsForYear(2026);
	}

	@Test
	void anlageNAndSonderausgabenPartyDonationCreditAndVorsorgeCalculateRefund() {
		TaxDeclaration decl = TaxDeclaration.defaultForYear(2026);
		decl.setFilingStatus(TaxFilingStatus.SINGLE);
		decl.setCommutingDays(150);
		decl.setCommutingKmOneWay(25); // 20*0.30 + 5*0.38 = 7.90 * 150 = 1185.00
		decl.setHomeofficeDays(60);    // 60 * 6 = 360.00
		decl.setLohnsteuerWithheld(new BigDecimal("9500.00"));

		List<TaxItem> items = List.of(
				item(TaxItemDirection.INCOME, TaxAnlageCode.N, "EINKUENFTE_N", "LOHNSTEUERBESCHEINIGUNG", "50000.00"),
				item(TaxItemDirection.EXPENSE, TaxAnlageCode.N, "WERBUNGSKOSTEN_N", "ARBEITSMITTEL", "800.00"),
				item(TaxItemDirection.EXPENSE, TaxAnlageCode.SONDERAUSGABEN, "SPENDEN", "SPENDEN_PARTEIEN", "400.00"),
				item(TaxItemDirection.EXPENSE, TaxAnlageCode.VORSORGEAUFWAND, "VORSORGEAUFWAND", "RV_BEITRAG", "4650.00"),
				item(TaxItemDirection.EXPENSE, TaxAnlageCode.VORSORGEAUFWAND, "VORSORGEAUFWAND", "BASIS_KV", "4100.00"));

		AnnualTaxResult res = service.calculate(decl, items, params2026);

		// Werbungskosten = 800 + 1185 + 360 = 2345 > 1230 -> Einkünfte N = 50000 - 2345 = 47655
		assertEquals(0, new BigDecimal("47655.00").compareTo(res.summeDerEinkuenfte()));
		// § 34g direct credit = 50% of 400 = 200.00
		assertEquals(0, new BigDecimal("200.00").compareTo(res.directTaxCredits()));
		// Vorsorgeaufwand = 4650 + 4100 = 8750, Sonderausgaben = 36 Pauschbetrag -> Deductions = 8786
		assertEquals(0, new BigDecimal("8786.00").compareTo(res.totalDeductionsFromGdE()));
		assertTrue(res.isRefund(), "Withheld 9,500 EUR should result in a tax refund");
	}

	@Test
	void anlageKapGuenstigerpruefungAppliesWhenProgressiveRateBelow25Percent() {
		TaxDeclaration decl = TaxDeclaration.defaultForYear(2026);
		decl.setFilingStatus(TaxFilingStatus.SINGLE);

		// Low total income (only 5,000 EUR interest) -> Sparer-Pauschbetrag 1,000 -> 4,000 EUR taxable KAP
		// Since 4,000 EUR is below Grundfreibetrag (12,348 EUR), progressive tax is 0 EUR vs. 1,000 EUR Abgeltungsteuer!
		List<TaxItem> items = List.of(
				item(TaxItemDirection.INCOME, TaxAnlageCode.KAP, "EINKUENFTE_KAP", "ZINSEN", "5000.00"));

		AnnualTaxResult res = service.calculate(decl, items, params2026);

		assertTrue(res.kapGuenstigerpruefungApplied());
		assertEquals(0, BigDecimal.ZERO.compareTo(res.kapTaxApplied()));
		assertEquals(0, BigDecimal.ZERO.compareTo(res.totalAnnualTaxLiability()));
	}

	@Test
	void marriedJointSplittingtarifReducesTaxVsSingle() {
		TaxDeclaration single = TaxDeclaration.defaultForYear(2026);
		single.setFilingStatus(TaxFilingStatus.SINGLE);
		TaxDeclaration joint = TaxDeclaration.defaultForYear(2026);
		joint.setFilingStatus(TaxFilingStatus.MARRIED_JOINT);

		List<TaxItem> items = List.of(
				item(TaxItemDirection.INCOME, TaxAnlageCode.N, "EINKUENFTE_N", "LOHNSTEUERBESCHEINIGUNG", "60000.00"));

		AnnualTaxResult resSingle = service.calculate(single, items, params2026);
		AnnualTaxResult resJoint = service.calculate(joint, items, params2026);

		assertTrue(resJoint.festgesetzteESt().compareTo(resSingle.festgesetzteESt()) < 0,
				"Splittingtarif must yield lower ESt than Einzelveranlagung");
	}

	private TaxItem item(TaxItemDirection dir, TaxAnlageCode anlage, String cat, String sub, String amount) {
		TaxItem ti = new TaxItem();
		ti.setTaxYear(2026);
		ti.setDirection(dir);
		ti.setEntryDate(LocalDate.of(2026, 6, 15));
		ti.setAnlageCode(anlage.name());
		ti.setCategoryCode(cat);
		ti.setSubcategoryCode(sub);
		ti.setAmount(new BigDecimal(amount));
		ti.setDescription(sub);
		return ti;
	}
}
