package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.mcp.McpSessionTools;
import de.oberamsystems.slm.model.Employer;
import de.oberamsystems.slm.model.EmployerRepository;
import de.oberamsystems.slm.model.EmploymentType;
import de.oberamsystems.slm.model.PayType;
import de.oberamsystems.slm.model.SalaryPeriod;
import de.oberamsystems.slm.model.SpecialPaymentType;
import de.oberamsystems.slm.model.WorkingContract;
import de.oberamsystems.slm.model.WorkingSession;
import de.oberamsystems.slm.model.WorkingSessionRepository;
import de.oberamsystems.slm.service.SalaryService;
import de.oberamsystems.slm.service.SalaryService.SalaryReport;
import de.oberamsystems.slm.service.WorkingContractService;
import de.oberamsystems.slm.util.SalaryTimeRange;

class SalaryIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	private MockMvc mockMvc;

	@Autowired
	private WorkingSessionRepository workingSessionRepo;

	@Autowired
	private WorkingContractService contractService;

	@Autowired
	private EmployerRepository employerRepo;

	@Autowired
	private SalaryService salaryService;

	@Autowired
	private McpSessionTools mcpSessionTools;

	@BeforeEach
	void setUp() {
		this.mockMvc = webAppContextSetup(context).apply(springSecurity()).build();
	}

	@Test
	@Transactional
	@WithMockUser(username = "simon", roles = { "USER" })
	void financeManagementAndEmploymentSalaryWorkEndToEnd() throws Exception {
		Employer acme = employerRepo.saveAndFlush(new Employer("Acme Systems GmbH"));
		Employer nordic = employerRepo.saveAndFlush(new Employer("Nordic Cloud AG"));

		ZonedDateTime now = ZonedDateTime.now(TimeZoneConfig.getZoneId());
		LocalDate startOfYear = now.toLocalDate().withDayOfYear(1);

		WorkingContract acmeContract = new WorkingContract();
		acmeContract.setEmployer(acme);
		acmeContract.setTitle("Werkstudent Dev");
		acmeContract.setStartDate(startOfYear.minusYears(1));
		acmeContract.setEmploymentType(EmploymentType.WERKSTUDENT);
		acmeContract = contractService.createContractWithInitialPeriod(
				acmeContract, PayType.HOURLY, new BigDecimal("20.00"), null, "Initial");

		// Wage increase to 25.00 EUR/h starting 1st of this month
		SalaryPeriod raisedPeriod = contractService.addSalaryPeriod(
				acmeContract.getId(), PayType.HOURLY, new BigDecimal("25.00"), null,
				now.toLocalDate().withDayOfMonth(1), "Raise");

		WorkingContract nordicContract = new WorkingContract();
		nordicContract.setEmployer(nordic);
		nordicContract.setTitle("Minijob Support");
		nordicContract.setStartDate(startOfYear.minusYears(1));
		nordicContract.setEmploymentType(EmploymentType.MINIJOB);
		nordicContract = contractService.createContractWithInitialPeriod(
				nordicContract, PayType.HOURLY, new BigDecimal("15.00"), null, "Minijob");
		SalaryPeriod nordicPeriod = contractService.findActiveSalaryPeriod(nordicContract.getId()).orElseThrow();

		// 1. Session this month: 4h raw - 30m break = 3.5h net @ 25.00 EUR/h = 87.50 EUR
		OffsetDateTime start1 = now.withDayOfMonth(1).withHour(9).withMinute(0).withSecond(0).withNano(0).toOffsetDateTime();
		WorkingSession ws1 = new WorkingSession(acmeContract, raisedPeriod, "Spring Migration", "Architecture");
		ws1.setStart(start1);
		ws1.setEnd(start1.plusHours(4));
		ws1.setBreakDuration(Duration.ofMinutes(30));
		workingSessionRepo.saveAndFlush(ws1);

		// 2. Special payment (Weihnachtsgeld) this month: 200.00 EUR
		contractService.addSpecialPayment(
				acmeContract.getId(), SpecialPaymentType.WEIHNACHTSGELD, now.toLocalDate(),
				new BigDecimal("200.00"), null, true, "Weihnachtsgeld");

		// 3. Session last year: 2h net @ 15.00 EUR/h = 30.00 EUR
		OffsetDateTime lastYearStart = now.minusYears(1).withMonth(6).withDayOfMonth(10).withHour(10).withMinute(0).withSecond(0).withNano(0).toOffsetDateTime();
		WorkingSession wsLastYear = new WorkingSession(nordicContract, nordicPeriod, "Legacy Support", "Support");
		wsLastYear.setStart(lastYearStart);
		wsLastYear.setEnd(lastYearStart.plusHours(2));
		wsLastYear.setBreakDuration(Duration.ZERO);
		workingSessionRepo.saveAndFlush(wsLastYear);

		// Verify service calculations for THIS_MONTH (87.50 + 200.00 = 287.50)
		SalaryReport thisMonthReport = salaryService.calculateSalary(SalaryTimeRange.THIS_MONTH, null, now);
		assertEquals(0, new BigDecimal("287.50").compareTo(thisMonthReport.totalEarnings()));
		assertEquals(0, new BigDecimal("87.50").compareTo(thisMonthReport.regularEarnings()));
		assertEquals(0, new BigDecimal("200.00").compareTo(thisMonthReport.specialPaymentEarnings()));
		assertEquals(0, new BigDecimal("3.50").compareTo(thisMonthReport.totalBillableHours()));

		// Verify TOTAL (287.50 + 30.00 = 317.50)
		SalaryReport totalReport = salaryService.calculateSalary(SalaryTimeRange.TOTAL, null, now);
		assertEquals(0, new BigDecimal("317.50").compareTo(totalReport.totalEarnings()));

		// Verify Finance Management hub, Tax tile & legacy /spend-management redirect
		mockMvc.perform(get("/finance-management"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Finance Management")))
				.andExpect(content().string(containsString("href=\"/salary\"")))
				.andExpect(content().string(containsString("href=\"/tax\"")));

		mockMvc.perform(get("/spend-management"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/finance-management"));

		// Verify /salary view
		mockMvc.perform(get("/salary"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("287,50 €")))
				.andExpect(content().string(containsString("Werkstudent Dev")));

		// Verify MCP getSalarySummary
		Map<String, Object> mcpRes = mcpSessionTools.getSalarySummary("TOTAL", null);
		assertEquals("TOTAL", mcpRes.get("range"));
		assertEquals(0, new BigDecimal("317.50").compareTo((BigDecimal) mcpRes.get("totalEarningsEur")));
	}
}
