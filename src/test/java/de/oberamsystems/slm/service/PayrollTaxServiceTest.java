package de.oberamsystems.slm.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import de.oberamsystems.slm.model.CareInsuranceType;
import de.oberamsystems.slm.model.Employer;
import de.oberamsystems.slm.model.EmploymentType;
import de.oberamsystems.slm.model.HealthInsuranceType;
import de.oberamsystems.slm.model.InsurancePeriod;
import de.oberamsystems.slm.model.PensionInsuranceType;
import de.oberamsystems.slm.model.SalaryPeriodRepository;
import de.oberamsystems.slm.model.SpecialPaymentRepository;
import de.oberamsystems.slm.model.TaxYearParameters;
import de.oberamsystems.slm.model.TaxYearParametersRepository;
import de.oberamsystems.slm.model.WorkingContract;
import de.oberamsystems.slm.model.WorkingContractRepository;
import de.oberamsystems.slm.model.WorkingSessionRepository;
import de.oberamsystems.slm.service.PayrollTaxService.PayrollBreakdown;

class PayrollTaxServiceTest {

	private PayrollTaxService service;
	private TaxYearParameters params2026;
	private TaxYearParameters params2025;
	private InsurancePeriod defaultGkv;

	@BeforeEach
	void setUp() {
		service = new PayrollTaxService(
				mock(TaxYearParametersRepository.class),
				mock(WorkingContractRepository.class),
				mock(SalaryPeriodRepository.class),
				mock(WorkingSessionRepository.class),
				mock(SpecialPaymentRepository.class),
				mock(InsurancePeriodService.class));
		params2026 = TaxYearParameters.defaultsForYear(2026);
		params2025 = TaxYearParameters.defaultsForYear(2025);
		defaultGkv = gkv("TK", "2.50");
	}

	@Test
	void regularEmployeeGkvGpvCalculatesTaxesAndSocialInsurance() {
		WorkingContract c = baseContract("Software Engineer", EmploymentType.REGULAR);
		c.setTaxClass((short) 1);
		c.setChurchTax(true);
		c.setFederalState("BY");
		c.setChildlessOver23(true);
		c.setPensionInsuranceType(PensionInsuranceType.GRV);

		PayrollBreakdown bd = service.calculateMonthlyPayroll(c, defaultGkv, new BigDecimal("4000.00"), BigDecimal.ZERO, params2026);

		assertFalse(bd.midijobApplied());
		assertEquals("TK (GKV 2.50%)", bd.insuranceProviderLabel());
		assertEquals(0, new BigDecimal("372.00").compareTo(bd.rvEmployee()));
		assertEquals(0, new BigDecimal("52.00").compareTo(bd.avEmployee()));
		assertEquals(0, new BigDecimal("342.00").compareTo(bd.kvEmployee()));
		assertEquals(0, new BigDecimal("96.00").compareTo(bd.pvEmployee()));
		assertTrue(bd.lohnsteuer().compareTo(BigDecimal.ZERO) > 0);
		assertTrue(bd.kirchensteuer().compareTo(BigDecimal.ZERO) > 0);
		assertEquals(0, bd.totalGross().subtract(bd.totalTaxes()).subtract(bd.totalSocialInsurance()).compareTo(bd.netPayroll()));
	}

	@Test
	void switchingKrankenkasseChangesKvEmployeeShare() {
		WorkingContract c = baseContract("Software Engineer", EmploymentType.REGULAR);
		InsurancePeriod aok = gkv("AOK Bayern", "2.69");
		InsurancePeriod tk = gkv("TK", "2.45");

		PayrollBreakdown bdAok = service.calculateMonthlyPayroll(c, aok, new BigDecimal("4000.00"), BigDecimal.ZERO, params2026);
		PayrollBreakdown bdTk = service.calculateMonthlyPayroll(c, tk, new BigDecimal("4000.00"), BigDecimal.ZERO, params2026);

		assertTrue(bdAok.kvEmployee().compareTo(bdTk.kvEmployee()) > 0, "Higher Zusatzbeitrag on AOK must yield higher KV deduction");
	}

	@Test
	void werkstudentenprivilegExemptsKvPvAvAndTracksSelfPaidStudentKvPv() {
		WorkingContract c = baseContract("Werkstudent Dev", EmploymentType.WERKSTUDENT);
		c.setTaxClass((short) 1);
		c.setPensionInsuranceType(PensionInsuranceType.GRV);

		InsurancePeriod studentIns = gkv("TK Student", "2.45");
		studentIns.setSelfPaidStudentKvPvMonthly(new BigDecimal("138.50"));

		PayrollBreakdown bd = service.calculateMonthlyPayroll(c, studentIns, new BigDecimal("1500.00"), BigDecimal.ZERO, params2026);

		assertTrue(bd.midijobApplied());
		assertEquals(0, BigDecimal.ZERO.compareTo(bd.kvEmployee()));
		assertEquals(0, BigDecimal.ZERO.compareTo(bd.pvEmployee()));
		assertEquals(0, BigDecimal.ZERO.compareTo(bd.avEmployee()));
		assertTrue(bd.rvEmployee().compareTo(BigDecimal.ZERO) > 0);
		assertTrue(bd.rvEmployee().compareTo(new BigDecimal("139.50")) < 0);
		assertEquals(0, new BigDecimal("138.50").compareTo(bd.selfPaidStudentKvPv()));
		assertEquals(0, bd.netPayroll().subtract(new BigDecimal("138.50")).compareTo(bd.netAfterStudentKvPv()));
	}

	@Test
	void minijobPauschalsteuerAndRvOptOutProducesZeroEmployeeDeductions() {
		WorkingContract c = baseContract("Minijob Barista", EmploymentType.MINIJOB);
		c.setMinijobPauschalsteuer(true);
		c.setPensionInsuranceType(PensionInsuranceType.MINIJOB_OPT_OUT);

		PayrollBreakdown bd = service.calculateMonthlyPayroll(c, defaultGkv, new BigDecimal("550.00"), BigDecimal.ZERO, params2026);

		assertEquals(0, BigDecimal.ZERO.compareTo(bd.totalTaxes()));
		assertEquals(0, BigDecimal.ZERO.compareTo(bd.totalSocialInsurance()));
		assertEquals(0, new BigDecimal("550.00").compareTo(bd.netPayroll()));

		c.setPensionInsuranceType(PensionInsuranceType.GRV);
		PayrollBreakdown bdWithRv = service.calculateMonthlyPayroll(c, defaultGkv, new BigDecimal("550.00"), BigDecimal.ZERO, params2026);
		assertEquals(0, new BigDecimal("19.80").compareTo(bdWithRv.rvEmployee()));
		assertEquals(0, new BigDecimal("530.20").compareTo(bdWithRv.netPayroll()));
	}

	@Test
	void pkvAndPpvUseFixedEmployeeAmountsAndBbgCapsHighSalaries() {
		WorkingContract c = baseContract("Senior Architect", EmploymentType.REGULAR);
		c.setPensionInsuranceType(PensionInsuranceType.GRV);

		InsurancePeriod pkv = new InsurancePeriod();
		pkv.setProviderName("Debeka PKV");
		pkv.setHealthInsuranceType(HealthInsuranceType.PKV);
		pkv.setPkvMonthlyEmployee(new BigDecimal("420.00"));
		pkv.setCareInsuranceType(CareInsuranceType.PPV);
		pkv.setPpvMonthlyEmployee(new BigDecimal("55.00"));

		PayrollBreakdown bd = service.calculateMonthlyPayroll(c, pkv, new BigDecimal("10000.00"), BigDecimal.ZERO, params2026);

		assertEquals(0, new BigDecimal("420.00").compareTo(bd.kvEmployee()));
		assertEquals(0, new BigDecimal("55.00").compareTo(bd.pvEmployee()));
		assertEquals(0, new BigDecimal("785.85").compareTo(bd.rvEmployee()));
		assertEquals(0, new BigDecimal("109.85").compareTo(bd.avEmployee()));
	}

	@Test
	void einmalbezugWeihnachtsgeldIncreasesTaxViaAnnualDifferenceMethod() {
		WorkingContract c = baseContract("Software Engineer", EmploymentType.REGULAR);
		PayrollBreakdown regularOnly = service.calculateMonthlyPayroll(c, defaultGkv, new BigDecimal("3500.00"), BigDecimal.ZERO, params2026);
		PayrollBreakdown withBonus = service.calculateMonthlyPayroll(c, defaultGkv, new BigDecimal("3500.00"), new BigDecimal("2000.00"), params2026);

		assertEquals(0, new BigDecimal("5500.00").compareTo(withBonus.totalGross()));
		assertTrue(withBonus.lohnsteuer().compareTo(regularOnly.lohnsteuer()) > 0);
		assertTrue(withBonus.rvEmployee().compareTo(regularOnly.rvEmployee()) > 0);
		assertTrue(withBonus.netPayroll().compareTo(regularOnly.netPayroll()) > 0);
	}

	@Test
	void taxYear2026HasLowerIncomeTaxThan2025DueToHigherGrundfreibetrag() {
		WorkingContract c = baseContract("Developer", EmploymentType.REGULAR);
		PayrollBreakdown bd2025 = service.calculateMonthlyPayroll(c, defaultGkv, new BigDecimal("3500.00"), BigDecimal.ZERO, params2025);
		PayrollBreakdown bd2026 = service.calculateMonthlyPayroll(c, defaultGkv, new BigDecimal("3500.00"), BigDecimal.ZERO, params2026);

		assertTrue(bd2026.lohnsteuer().compareTo(bd2025.lohnsteuer()) < 0);
	}

	private InsurancePeriod gkv(String provider, String zusatzbeitrag) {
		InsurancePeriod ip = new InsurancePeriod();
		ip.setProviderName(provider);
		ip.setHealthInsuranceType(HealthInsuranceType.GKV);
		ip.setGkvZusatzbeitragPct(new BigDecimal(zusatzbeitrag));
		ip.setCareInsuranceType(CareInsuranceType.GPV);
		return ip;
	}

	private WorkingContract baseContract(String title, EmploymentType type) {
		WorkingContract c = new WorkingContract();
		c.setEmployer(new Employer(1L, "Test GmbH"));
		c.setTitle(title);
		c.setEmploymentType(type);
		c.setTaxClass((short) 1);
		c.setFederalState("BY");
		return c;
	}
}
