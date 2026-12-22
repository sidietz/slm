package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.mcp.McpTaxTools;
import de.oberamsystems.slm.model.CareInsuranceType;
import de.oberamsystems.slm.model.Employer;
import de.oberamsystems.slm.model.EmployerRepository;
import de.oberamsystems.slm.model.EmploymentType;
import de.oberamsystems.slm.model.HealthInsuranceType;
import de.oberamsystems.slm.model.InsurancePeriod;
import de.oberamsystems.slm.model.PayType;
import de.oberamsystems.slm.model.SalaryPeriod;
import de.oberamsystems.slm.model.SpecialPaymentType;
import de.oberamsystems.slm.model.TaxYearParametersRepository;
import de.oberamsystems.slm.model.WorkingContract;
import de.oberamsystems.slm.model.WorkingSession;
import de.oberamsystems.slm.model.WorkingSessionRepository;
import de.oberamsystems.slm.service.InsurancePeriodService;
import de.oberamsystems.slm.service.WorkingContractService;

class TaxAndWorkingContractIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	private MockMvc mockMvc;

	@Autowired
	private TaxYearParametersRepository taxYearRepo;

	@Autowired
	private EmployerRepository employerRepo;

	@Autowired
	private WorkingContractService contractService;

	@Autowired
	private InsurancePeriodService insurancePeriodService;

	@Autowired
	private WorkingSessionRepository workingSessionRepo;

	@Autowired
	private McpTaxTools mcpTaxTools;

	@BeforeEach
	void setUp() {
		this.mockMvc = webAppContextSetup(context).apply(springSecurity()).build();
	}

	@Test
	@Transactional
	@WithMockUser(username = "simon", roles = { "USER" })
	void fullWorkingContractWageIncreaseAndTaxLifecycle() throws Exception {
		// 1. Verify DB-backed tax_year_parameters seeded for 2025, 2026, 2027
		assertTrue(taxYearRepo.findById(2025).isPresent());
		assertTrue(taxYearRepo.findById(2026).isPresent());
		assertTrue(taxYearRepo.findById(2027).isPresent());

		// 2. Configure person-level InsurancePeriod history (AOK -> TK switch)
		insurancePeriodService.addInsurancePeriod(
				"AOK Bayern", HealthInsuranceType.GKV, new BigDecimal("2.69"), null,
				CareInsuranceType.GPV, null, new BigDecimal("135.00"),
				LocalDate.of(2026, 1, 1), "Initial AOK");
		insurancePeriodService.addInsurancePeriod(
				"Techniker Krankenkasse (TK)", HealthInsuranceType.GKV, new BigDecimal("2.45"), null,
				CareInsuranceType.GPV, null, new BigDecimal("138.50"),
				LocalDate.of(2026, 7, 1), "Switched to TK");

		List<InsurancePeriod> insPeriods = insurancePeriodService.listAllPeriods();
		assertEquals(2, insPeriods.size());
		assertEquals(1, insPeriods.stream().filter(InsurancePeriod::isActive).count());
		assertEquals("AOK Bayern", insurancePeriodService.resolveForDate(LocalDate.of(2026, 5, 15)).getProviderName());
		assertEquals("Techniker Krankenkasse (TK)", insurancePeriodService.resolveForDate(LocalDate.of(2026, 12, 10)).getProviderName());

		// 3. Create employer and Werkstudent contract with initial 20.00 EUR/h
		Employer acme = employerRepo.saveAndFlush(new Employer("Acme Software GmbH"));
		WorkingContract contract = new WorkingContract();
		contract.setEmployer(acme);
		contract.setTitle("Werkstudent Backend");
		contract.setStartDate(LocalDate.of(2026, 1, 1));
		contract.setEmploymentType(EmploymentType.WERKSTUDENT);
		contract = contractService.createContractWithInitialPeriod(
				contract, PayType.HOURLY, new BigDecimal("20.00"), null, "Initial rate");

		SalaryPeriod p1 = contractService.findActiveSalaryPeriod(contract.getId()).orElseThrow();
		assertEquals(0, new BigDecimal("20.00").compareTo(p1.getHourlyRate()));

		// 3. Log a session under period 1 (before wage increase)
		OffsetDateTime mayStart = ZonedDateTime.of(2026, 5, 10, 9, 0, 0, 0, TimeZoneConfig.getZoneId()).toOffsetDateTime();
		WorkingSession wsOld = new WorkingSession(contract, p1, "Legacy API", "Dev");
		wsOld.setStart(mayStart);
		wsOld.setEnd(mayStart.plusHours(5));
		wsOld.setBreakDuration(Duration.ZERO);
		wsOld = workingSessionRepo.saveAndFlush(wsOld);

		// 4. Add wage increase to 24.00 EUR/h effective 2026-10-01 -> closes p1, opens p2
		SalaryPeriod p2 = contractService.addSalaryPeriod(
				contract.getId(), PayType.HOURLY, new BigDecimal("24.00"), null,
				LocalDate.of(2026, 10, 1), "Q4 raise");
		assertNotEquals(p1.getId(), p2.getId());

		List<SalaryPeriod> periods = contractService.listSalaryPeriods(contract.getId());
		assertEquals(2, periods.size());
		assertEquals(1, periods.stream().filter(SalaryPeriod::isActive).count());

		// Historical session still references frozen p1 (20.00 EUR/h), NOT p2
		WorkingSession reloadedOld = workingSessionRepo.findById(wsOld.getId()).orElseThrow();
		assertEquals(p1.getId(), reloadedOld.getSalaryPeriod().getId());

		// Retroactive date lookup resolves p1 for May and p2 for December
		assertEquals(p1.getId(), contractService.resolveSalaryPeriodForDate(contract.getId(), LocalDate.of(2026, 5, 15)).getId());
		assertEquals(p2.getId(), contractService.resolveSalaryPeriodForDate(contract.getId(), LocalDate.of(2026, 12, 10)).getId());

		// 5. Submit new WorkingSession via POST /working-sessions -> auto-freezes p2
		mockMvc.perform(post("/working-sessions")
						.with(csrf())
						.param("workingContractId", contract.getId().toString())
						.param("project", "Spring Boot 4")
						.param("start", "2026-12-10T09:00")
						.param("end", "2026-12-10T13:00")
						.param("breakMinutes", "0"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/working-sessions"));

		// 6. Add Weihnachtsgeld special payment
		contractService.addSpecialPayment(
				contract.getId(), SpecialPaymentType.WEIHNACHTSGELD, LocalDate.of(2026, 12, 1),
				new BigDecimal("500.00"), null, true, "Weihnachtsgeld 2026");

		// 7. Verify UI endpoints: /working-contracts, /working-sessions, /freelance-sessions, /tax
		mockMvc.perform(get("/working-contracts"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Werkstudent Backend")))
				.andExpect(content().string(containsString("Weihnachtsgeld 2026")));

		mockMvc.perform(get("/working-sessions"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Spring Boot 4")));

		mockMvc.perform(get("/freelance-sessions"))
				.andExpect(status().isOk());

		mockMvc.perform(get("/tax").param("range", "THIS_YEAR"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Werkstudent Backend")))
				.andExpect(content().string(containsString("Self-paid Student KV/PV")));

		// 8. Verify MCP Tax tools (including listInsurancePeriods)
		assertEquals(2, mcpTaxTools.listInsurancePeriods().size());
		List<Map<String, Object>> mcpContracts = mcpTaxTools.listWorkingContracts(true);
		assertTrue(mcpContracts.stream().anyMatch(m -> "Werkstudent Backend".equals(m.get("title"))));

		Map<String, Object> taxSummary = mcpTaxTools.getPayrollTaxSummary("THIS_YEAR", contract.getId().toString());
		assertEquals("THIS_YEAR", taxSummary.get("range"));
		assertTrue(((BigDecimal) taxSummary.get("totalGrossEur")).compareTo(BigDecimal.ZERO) > 0);
		assertEquals(3, mcpTaxTools.listTaxYearParameters().size());
	}
}
