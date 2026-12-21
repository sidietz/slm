package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.mcp.McpAccountingTools;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingTransactionRepository;
import de.oberamsystems.slm.model.ScheduleFrequency;
import de.oberamsystems.slm.service.AccountingBookService;
import de.oberamsystems.slm.service.AccountingCsvService;
import de.oberamsystems.slm.service.AccountingScheduledService;
import de.oberamsystems.slm.service.AccountingService;
import de.oberamsystems.slm.service.AccountingService.SplitInput;
import de.oberamsystems.slm.service.AccountingTemplateService;

@Transactional
public class AccountingPhase4IT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext webApplicationContext;
	@Autowired
	private AccountingBookService bookService;
	@Autowired
	private AccountingCsvService csvService;
	@Autowired
	private AccountingService accountingService;
	@Autowired
	private AccountingTemplateService templateService;
	@Autowired
	private AccountingScheduledService scheduledService;
	@Autowired
	private AccountingAccountRepository accountRepo;
	@Autowired
	private AccountingTransactionRepository transactionRepo;
	@Autowired
	private McpAccountingTools mcpTools;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
	}

	@Test
	void closeYearAndOpenNextYearCopiesAccountsAnfangsbestandTemplatesAndLocksOldYear() throws Exception {
		AccountingBook book2025 = bookService.createEmptyBook(2025, "FY 2025");
		UUID id2025 = Objects.requireNonNull(book2025.getId());
		csvService.seedGermanStandardChartOfAccounts(book2025);

		long accountCount2025 = accountRepo.countByBookId(id2025);
		assertTrue(accountCount2025 > 50);

		AccountingAccount giro2025 = accountRepo.findByBookIdAndFullNameIgnoreCase(id2025, "Aktiva:Barvermögen:Girokonto").orElseThrow();
		AccountingAccount salary2025 = accountRepo.findByBookIdAndFullNameIgnoreCase(id2025, "Erträge:Gehalt:Gehalt").orElseThrow();
		AccountingAccount food2025 = accountRepo.findByBookIdAndFullNameIgnoreCase(id2025, "Aufwendungen:Lebensmittel").orElseThrow();

		// Record 2025 income (2000.00), expense (400.00), and BAföG 50/50 payout (934.00)
		accountingService.recordTransaction(LocalDate.of(2025, 3, 1), "Salary March", null, null, List.of(
				new SplitInput(Objects.requireNonNull(giro2025.getId()), new BigDecimal("2000.00"), null),
				new SplitInput(Objects.requireNonNull(salary2025.getId()), new BigDecimal("-2000.00"), null)));
		accountingService.recordTransaction(LocalDate.of(2025, 3, 15), "Groceries March", null, null, List.of(
				new SplitInput(Objects.requireNonNull(food2025.getId()), new BigDecimal("400.00"), null),
				new SplitInput(Objects.requireNonNull(giro2025.getId()), new BigDecimal("-400.00"), null)));

		var bafogTpl = templateService.createBafogPreset(book2025);
		templateService.applyTemplate(Objects.requireNonNull(bafogTpl.getId()), null, new BigDecimal("934.00"),
				LocalDate.of(2025, 4, 1), null, null);
		scheduledService.createSchedule("Monthly BAföG", Objects.requireNonNull(bafogTpl.getId()),
				new BigDecimal("934.00"), ScheduleFrequency.MONTHLY, LocalDate.of(2025, 12, 1), null, null);

		// Preview rollover via MCP tool
		Map<String, Object> preview = mcpTools.previewFiscalYearRollover(2025);
		assertEquals(2025, preview.get("sourceYear"));
		assertEquals(2026, preview.get("targetYear"));
		assertEquals(2, preview.get("carryForwardCount")); // Girokonto (2534.00) + BAföG Loan (467.00)
		assertEquals(new BigDecimal("2067.00"), preview.get("openingEquityDisplayBalance")); // 2534.00 - 467.00

		// Execute rollover: Close 2025 & Open 2026
		var result = bookService.closeAndOpenNextYear(2025, null, true);
		assertEquals(2025, result.sourceYear());
		assertEquals(2026, result.targetYear());
		assertEquals((int) accountCount2025, result.accountsCopied());
		assertEquals(2, result.openingBalancesCarried());
		assertEquals(1, result.templatesCopied());
		assertEquals(1, result.schedulesCopied());

		// 1. Verify 2025 is locked (read-only)
		AccountingBook closed2025 = bookService.resolveBook(2025);
		assertTrue(closed2025.isClosed());
		assertThrows(IllegalStateException.class, () -> accountingService.recordTransaction(
				LocalDate.of(2025, 12, 20), "Late Expense", null, null, List.of(
						new SplitInput(Objects.requireNonNull(food2025.getId()), new BigDecimal("10.00"), null),
						new SplitInput(Objects.requireNonNull(giro2025.getId()), new BigDecimal("-10.00"), null))));
		assertThrows(IllegalStateException.class, () -> accountingService.createAccount(
				closed2025, null, AccountType.EXPENSE, "Blocked", null, null, null, null, "EUR", false, false, false));

		// 2. Verify 2026 balances & clean Income/Expense start
		AccountingBook book2026 = bookService.resolveBook(2026);
		UUID id2026 = Objects.requireNonNull(book2026.getId());
		assertFalse(book2026.isClosed());
		assertEquals(accountCount2025, accountRepo.countByBookId(id2026));
		assertEquals(1L, transactionRepo.countByBookId(id2026)); // Anfangsbestand 2026

		var summary2026 = accountingService.getLedgerSummary(id2026);
		assertEquals(new BigDecimal("2534.00"), summary2026.totalAssets());
		assertEquals(new BigDecimal("467.00"), summary2026.totalLiabilities());
		assertEquals(new BigDecimal("2067.00"), summary2026.netWorth());

		// Income & Expense in 2026 start at 0.00
		AccountingAccount food2026 = accountRepo.findByBookIdAndFullNameIgnoreCase(id2026, "Aufwendungen:Lebensmittel").orElseThrow();
		Map<UUID, BigDecimal> raw2026 = accountingService.getRawBalancesByAccountForBook(id2026);
		assertEquals(BigDecimal.ZERO, raw2026.getOrDefault(food2026.getId(), BigDecimal.ZERO));

		// 3. Verify cloned schedule in 2026 has nextRunDate >= 2026-01-01
		var scheds2026 = scheduledService.listAll(id2026);
		assertEquals(1, scheds2026.size());
		assertEquals(LocalDate.of(2026, 1, 1), scheds2026.get(0).getNextRunDate());

		// 4. Verify per-book import works on an empty 2024 book even while 2025 & 2026 are populated
		AccountingBook book2024 = bookService.createEmptyBook(2024, "Historical");
		var seed2024 = csvService.seedGermanStandardChartOfAccounts(book2024);
		assertTrue(seed2024.created() > 50);

		// 5. Verify MCP listFiscalYears & UI pages
		List<Map<String, Object>> years = mcpTools.listFiscalYears();
		assertTrue(years.size() >= 3);

		mockMvc.perform(get("/accounting").param("year", "2025"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("read-only archive")));

		mockMvc.perform(get("/accounting/year-end-close").param("year", "2026"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Anfangsbestand Carry-Forward Preview")));

		// 6. Verify reopen safety valve
		bookService.reopenBook(2025);
		assertFalse(bookService.resolveBook(2025).isClosed());
	}
}
