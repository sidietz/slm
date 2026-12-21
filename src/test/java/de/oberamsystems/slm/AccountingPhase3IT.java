package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.mcp.McpAccountingTools;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingAttachment;
import de.oberamsystems.slm.model.AccountingScheduledTx;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.AccountingTransactionRepository;
import de.oberamsystems.slm.model.ScheduleFrequency;
import de.oberamsystems.slm.service.AccountingAttachmentStorageService;
import de.oberamsystems.slm.service.AccountingBudgetService;
import de.oberamsystems.slm.service.AccountingCsvService;
import de.oberamsystems.slm.service.AccountingGnuCashXmlService;
import de.oberamsystems.slm.service.AccountingScheduledService;
import de.oberamsystems.slm.service.AccountingService;
import de.oberamsystems.slm.service.AccountingService.SplitInput;
import de.oberamsystems.slm.service.AccountingTemplateService;
import de.oberamsystems.slm.service.AccountingYearEndService;

@Transactional
public class AccountingPhase3IT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext webApplicationContext;
	@Autowired
	private AccountingGnuCashXmlService xmlService;
	@Autowired
	private AccountingCsvService csvService;
	@Autowired
	private AccountingService accountingService;
	@Autowired
	private AccountingTemplateService templateService;
	@Autowired
	private AccountingScheduledService scheduledService;
	@Autowired
	private AccountingBudgetService budgetService;
	@Autowired
	private AccountingAttachmentStorageService attachmentService;
	@Autowired
	private AccountingYearEndService yearEndService;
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
	void importsRealGnuCashXmlFileAndBlocksSubsequentImportsOnNonEmptyLedger() throws Exception {
		Path gnucashFile = Path.of("gnucash.gnucash");
		assertTrue(Files.exists(gnucashFile), "Reference gnucash.gnucash file must exist in repository root");

		try (InputStream is = Files.newInputStream(gnucashFile)) {
			var res = xmlService.importGnuCashXml(is);
			assertEquals(106, res.accountsImported(), "Expected 106 non-root accounts from gnucash.gnucash");
			assertEquals(519, res.transactionsImported(), "Expected 519 real transactions (excluding template-transactions)");
		}

		// Service guard: second XML import must fail when ledger is non-empty
		try (InputStream is = Files.newInputStream(gnucashFile)) {
			assertThrows(IllegalStateException.class, () -> xmlService.importGnuCashXml(is));
		}

		// Controller guards: CSV import, XML import, and GCCA seed must be rejected when accounts exist
		MockMultipartFile dummyCsv = new MockMultipartFile("file", "accounts.csv", "text/csv", "a,b".getBytes());
		mockMvc.perform(multipart("/accounting/import-csv").file(dummyCsv).with(csrf()))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/accounting"))
				.andExpect(flash().attributeExists("errorMessage"));

		MockMultipartFile dummyXml = new MockMultipartFile("file", "book.gnucash", "application/xml", "<xml/>".getBytes());
		mockMvc.perform(multipart("/accounting/import-gnucash-xml").file(dummyXml).with(csrf()))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/accounting"))
				.andExpect(flash().attributeExists("errorMessage"));

		mockMvc.perform(post("/accounting/seed-gcca").with(csrf()))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/accounting"))
				.andExpect(flash().attributeExists("errorMessage"));
	}

	@Test
	void scheduledBafogRecurrenceAndMcpTools() throws Exception {
		csvService.seedGermanStandardChartOfAccounts();
		var tpl = templateService.createBafogPreset();

		LocalDate dueDate = LocalDate.of(2026, 12, 1);
		AccountingScheduledTx sched = scheduledService.createSchedule(
				"Monthly BAföG",
				Objects.requireNonNull(tpl.getId()),
				new BigDecimal("934.00"),
				ScheduleFrequency.MONTHLY,
				dueDate,
				null,
				"50% Grant + 50% Loan");

		assertEquals(1, scheduledService.getDueSchedules(LocalDate.of(2026, 12, 13)).size());
		assertEquals(1, mcpTools.listScheduledTransactions(true).size());

		Map<String, Object> posted = mcpTools.postDueScheduledTransactions("2026-12-13");
		assertEquals(1, posted.get("postedCount"));

		AccountingScheduledTx refreshed = scheduledService.listAll().stream()
				.filter(s -> Objects.equals(s.getId(), sched.getId()))
				.findFirst().orElseThrow();
		assertEquals(LocalDate.of(2027, 1, 1), refreshed.getNextRunDate());
		assertEquals(dueDate, refreshed.getLastRunDate());

		mockMvc.perform(get("/accounting/scheduled"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Monthly BAföG")));
	}

	@Test
	void monthlyAndYearlyBudgetsAndCopyPreviousMonth() throws Exception {
		csvService.seedGermanStandardChartOfAccounts();
		AccountingAccount giro = accountRepo.findByFullNameIgnoreCase("Aktiva:Barvermögen:Girokonto").orElseThrow();
		AccountingAccount food = accountRepo.findByFullNameIgnoreCase("Aufwendungen:Lebensmittel").orElseThrow();

		// Set budget for Nov 2026 via MCP tool, then copy to Dec 2026
		Map<String, Object> setRes = mcpTools.setBudget("Aufwendungen:Lebensmittel", 2026, 11, new BigDecimal("400.00"), "Monthly food");
		assertEquals("SUCCESS", setRes.get("status"));

		int copied = budgetService.copyFromPreviousMonth(2026, 12);
		assertEquals(1, copied);

		// Book 150.00 € groceries in Dec 2026
		accountingService.recordTransaction(
				LocalDate.of(2026, 12, 5),
				"REWE Groceries",
				null,
				null,
				List.of(
						new SplitInput(Objects.requireNonNull(food.getId()), new BigDecimal("150.00"), null),
						new SplitInput(Objects.requireNonNull(giro.getId()), new BigDecimal("-150.00"), null)));

		var ov = budgetService.getBudgetOverview(2026, 12);
		assertEquals(1, ov.rows().size());
		assertEquals(new BigDecimal("400.00"), ov.rows().get(0).targetAmount());
		assertEquals(new BigDecimal("150.00"), ov.rows().get(0).actualAmount());
		assertEquals(new BigDecimal("250.00"), ov.rows().get(0).remainingAmount());
		assertFalse(ov.rows().get(0).overBudget());

		Map<String, Object> mcpBudgets = mcpTools.listBudgets(2026, 12);
		assertEquals(new BigDecimal("150.00"), mcpBudgets.get("totalActual"));

		mockMvc.perform(get("/accounting/budgets").param("year", "2026").param("month", "12"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Aufwendungen:Lebensmittel")));
	}

	@Test
	void receiptAttachmentsAndMultiCurrencyAndYearEndClose() throws Exception {
		csvService.seedGermanStandardChartOfAccounts();
		AccountingAccount giro = accountRepo.findByFullNameIgnoreCase("Aktiva:Barvermögen:Girokonto").orElseThrow();
		AccountingAccount salary = accountRepo.findByFullNameIgnoreCase("Erträge:Gehalt:Gehalt").orElseThrow();
		AccountingAccount food = accountRepo.findByFullNameIgnoreCase("Aufwendungen:Lebensmittel").orElseThrow();
		AccountingAccount equity = accountRepo.findByFullNameIgnoreCase("Anfangsbestand").orElseThrow();

		// Multi-currency USD account + split with nativeAmount & exchangeRate
		AccountingAccount usdAccount = accountingService.createAccount(
				null, AccountType.BANK, "USD Travel Card", null, "Foreign currency card", null, null, "USD", false, false, false);

		AccountingTransaction fxTx = accountingService.recordTransaction(
				LocalDate.of(2025, 6, 15),
				"USD Deposit",
				null,
				null,
				List.of(
						new SplitInput(Objects.requireNonNull(usdAccount.getId()), new BigDecimal("92.00"), "100 USD",
								new BigDecimal("100.00"), new BigDecimal("0.920000")),
						new SplitInput(Objects.requireNonNull(giro.getId()), new BigDecimal("-92.00"), null)));
		assertEquals(new BigDecimal("100.00"), fxTx.getSplits().get(0).getNativeAmount());

		// Receipt attachment upload, inline download, and delete
		byte[] pdfBytes = "%PDF-1.4 test receipt".getBytes();
		MockMultipartFile receipt = new MockMultipartFile("file", "invoice.pdf", "application/pdf", pdfBytes);
		AccountingAttachment att = attachmentService.store(Objects.requireNonNull(fxTx.getId()), receipt);

		mockMvc.perform(get("/accounting/attachments/" + att.getId()))
				.andExpect(status().isOk())
				.andExpect(content().bytes(pdfBytes));
		attachmentService.delete(Objects.requireNonNull(att.getId()));

		// Year-End Closing for 2025: 1000.00 Income, 250.00 Expense -> +750.00 Net Profit to Equity
		accountingService.recordTransaction(LocalDate.of(2025, 5, 1), "Salary May", null, null, List.of(
				new SplitInput(Objects.requireNonNull(giro.getId()), new BigDecimal("1000.00"), null),
				new SplitInput(Objects.requireNonNull(salary.getId()), new BigDecimal("-1000.00"), null)));
		accountingService.recordTransaction(LocalDate.of(2025, 5, 10), "Groceries May", null, null, List.of(
				new SplitInput(Objects.requireNonNull(food.getId()), new BigDecimal("250.00"), null),
				new SplitInput(Objects.requireNonNull(giro.getId()), new BigDecimal("-250.00"), null)));

		Map<String, Object> mcpPreview = mcpTools.previewYearEndClose(2025);
		assertEquals(new BigDecimal("1000.00"), mcpPreview.get("totalIncome"));
		assertEquals(new BigDecimal("250.00"), mcpPreview.get("totalExpense"));
		assertEquals(new BigDecimal("750.00"), mcpPreview.get("netResult"));

		AccountingTransaction closingTx = yearEndService.executeClosing(2025, Objects.requireNonNull(equity.getId()));
		assertEquals(LocalDate.of(2025, 12, 31), closingTx.getEntryDate());
		assertEquals("CLOSE-2025", closingTx.getNum());

		// After closing, 2025 income & expense balances are 0.00
		var afterPreview = yearEndService.previewClosing(2025);
		assertTrue(afterPreview.incomeLines().isEmpty());
		assertTrue(afterPreview.expenseLines().isEmpty());

		mockMvc.perform(get("/accounting/year-end-close").param("year", "2025"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Year-End Closing Entry")));
	}
}
