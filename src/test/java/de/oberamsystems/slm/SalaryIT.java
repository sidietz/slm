package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.math.BigDecimal;
import java.time.Duration;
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
import de.oberamsystems.slm.model.WorkingSession;
import de.oberamsystems.slm.model.WorkingSessionRepository;
import de.oberamsystems.slm.service.SalaryService;
import de.oberamsystems.slm.service.SalaryService.SalaryReport;
import de.oberamsystems.slm.util.SalaryTimeRange;

class SalaryIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	private MockMvc mockMvc;

	@Autowired
	private WorkingSessionRepository workingSessionRepo;

	@Autowired
	private EmployerRepository employerRepo;

	@Autowired
	private SalaryService salaryService;

	@Autowired
	private McpSessionTools mcpSessionTools;

	@BeforeEach
	void cleanUp() {
		this.mockMvc = webAppContextSetup(context).apply(springSecurity()).build();
		workingSessionRepo.deleteAll();
		employerRepo.deleteAll();
	}

	@Test
	@Transactional
	@WithMockUser(username = "simon", roles = { "USER" })
	void financeManagementAndSalaryCalculationsWorkEndToEnd() throws Exception {
		Employer acme = employerRepo.saveAndFlush(new Employer("Acme Systems GmbH"));
		Employer nordic = employerRepo.saveAndFlush(new Employer("Nordic Cloud AG"));

		ZonedDateTime now = ZonedDateTime.now(TimeZoneConfig.getZoneId());

		// 1. Billable session this month: 4h raw - 30m break = 3.5h net @ 100.00 EUR/h = 350.00 EUR
		OffsetDateTime start1 = now.withDayOfMonth(1).withHour(9).withMinute(0).withSecond(0).withNano(0).toOffsetDateTime();
		WorkingSession ws1 = new WorkingSession(acme, "Spring Migration", true, new BigDecimal("100.00"), "Architecture");
		ws1.setStart(start1);
		ws1.setEnd(start1.plusHours(4));
		ws1.setBreakDuration(Duration.ofMinutes(30));
		workingSessionRepo.saveAndFlush(ws1);

		// 2. Non-billable session this month: 2h net @ 100.00 EUR/h -> must NOT count toward earnings
		WorkingSession wsNonBillable = new WorkingSession(acme, "Internal Admin", false, new BigDecimal("100.00"), "Admin");
		wsNonBillable.setStart(start1.plusHours(5));
		wsNonBillable.setEnd(start1.plusHours(7));
		wsNonBillable.setBreakDuration(Duration.ZERO);
		workingSessionRepo.saveAndFlush(wsNonBillable);

		// 3. Billable session last year: 2h net @ 120.00 EUR/h = 240.00 EUR
		OffsetDateTime lastYearStart = now.minusYears(1).withMonth(6).withDayOfMonth(10).withHour(10).withMinute(0).withSecond(0).withNano(0).toOffsetDateTime();
		WorkingSession wsLastYear = new WorkingSession(nordic, "Legacy Audit", true, new BigDecimal("120.00"), "Consulting");
		wsLastYear.setStart(lastYearStart);
		wsLastYear.setEnd(lastYearStart.plusHours(2));
		wsLastYear.setBreakDuration(Duration.ZERO);
		workingSessionRepo.saveAndFlush(wsLastYear);

		// Verify service calculations for THIS_MONTH
		SalaryReport thisMonthReport = salaryService.calculateSalary(SalaryTimeRange.THIS_MONTH, null, false, now);
		assertEquals(0, new BigDecimal("350.00").compareTo(thisMonthReport.totalEarnings()));
		assertEquals(0, new BigDecimal("3.50").compareTo(thisMonthReport.totalBillableHours()));
		assertEquals(1, thisMonthReport.billableSessionCount());
		assertEquals(1, thisMonthReport.nonBillableSessionCount());
		assertEquals(1, thisMonthReport.sessions().size());
		assertEquals(1, thisMonthReport.employerBreakdown().size());

		// Verify service calculations for TOTAL (350 + 240 = 590 EUR, 5.50 h)
		SalaryReport totalReport = salaryService.calculateSalary(SalaryTimeRange.TOTAL, null, false, now);
		assertEquals(0, new BigDecimal("590.00").compareTo(totalReport.totalEarnings()));
		assertEquals(0, new BigDecimal("5.50").compareTo(totalReport.totalBillableHours()));
		assertEquals(2, totalReport.employerBreakdown().size());

		// Verify Finance Management hub & legacy /spend-management redirect
		mockMvc.perform(get("/finance-management"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Finance Management")))
				.andExpect(content().string(containsString("href=\"/salary\"")));

		mockMvc.perform(get("/spend-management"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/finance-management"));

		// Verify /salary default view (THIS_MONTH, hides non-billable by default)
		mockMvc.perform(get("/salary"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("350,00 €")))
				.andExpect(content().string(containsString("Spring Migration")))
				.andExpect(content().string(not(containsString("Internal Admin"))));

		// Verify /salary with includeNonBillable=true shows non-billable row but preserves 350,00 € total
		mockMvc.perform(get("/salary").param("range", "THIS_MONTH").param("includeNonBillable", "true"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("350,00 €")))
				.andExpect(content().string(containsString("Internal Admin")));

		// Verify /salary TOTAL and LAST_YEAR ranges
		mockMvc.perform(get("/salary").param("range", "TOTAL"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("590,00 €")))
				.andExpect(content().string(containsString("Legacy Audit")));

		mockMvc.perform(get("/salary").param("range", "LAST_YEAR"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("240,00 €")))
				.andExpect(content().string(containsString("Legacy Audit")));

		// Verify MCP tool getSalarySummary
		Map<String, Object> mcpRes = mcpSessionTools.getSalarySummary("TOTAL", null, false);
		assertEquals("TOTAL", mcpRes.get("range"));
		assertEquals(0, new BigDecimal("590.00").compareTo((BigDecimal) mcpRes.get("totalEarningsEur")));
		assertEquals(2, mcpRes.get("billableSessionCount"));
	}
}
