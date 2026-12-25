package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.mcp.McpAccountingTools;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.service.AccountingCsvService;
import de.oberamsystems.slm.service.AccountingCsvService.ImportResult;
import de.oberamsystems.slm.service.AccountingService;
import de.oberamsystems.slm.service.AccountingService.LedgerSummary;
import de.oberamsystems.slm.service.AccountingService.SplitInput;

@Transactional
public class AccountingIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private AccountingCsvService csvService;

	@Autowired
	private AccountingService accountingService;

	@Autowired
	private AccountingAccountRepository accountRepo;

	@Autowired
	private McpAccountingTools mcpAccountingTools;

	@Autowired
	private ToolCallbackProvider slmMcpToolCallbackProvider;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = webAppContextSetup(context).apply(springSecurity()).build();
	}

	@Test
	void gccaAndMykrCsvImportExportRoundTripAndCaseInsensitiveUpsert() throws Exception {
		ImportResult gcca = csvService.seedGermanStandardChartOfAccounts();
		assertEquals(103, gcca.created());
		assertEquals(0, gcca.updated());

		// Both BAföG accounts exist under distinct full paths
		AccountingAccount bafogIncome = accountRepo.findByFullNameIgnoreCase("Erträge:BAFöG").orElseThrow();
		AccountingAccount bafogLoan = accountRepo.findByFullNameIgnoreCase("Fremdkapital:Kredite:BAFöG").orElseThrow();
		assertNotNull(bafogIncome.getId());
		assertNotNull(bafogLoan.getId());
		assertFalse(bafogIncome.getId().equals(bafogLoan.getId()));

		// Import MYKR.csv if present in workspace root (tests case-insensitive Erträge:BAföG upsert)
		Path mykrPath = Path.of("MYKR.csv");
		if (Files.exists(mykrPath)) {
			try (InputStream is = Files.newInputStream(mykrPath)) {
				ImportResult mykr = csvService.importGnuCashAccountsCsv(is);
				assertTrue(mykr.totalProcessed() == 106);
				assertTrue(mykr.updated() > 50, "Expected overlapping GCCA accounts to be updated in place");
			}
		}

		// Export CSV and verify it re-imports cleanly with 0 new accounts
		String exported = csvService.exportGnuCashAccountsCsv();
		assertTrue(exported.startsWith(AccountingCsvService.GERMAN_HEADER));
		assertTrue(exported.contains("Fremdkapital:Kredite:BAFöG"));

		ImportResult reimport = csvService.importGnuCashAccountsCsv(
				new ByteArrayInputStream(exported.getBytes(StandardCharsets.UTF_8)));
		assertEquals(0, reimport.created());
		assertEquals(accountRepo.count(), reimport.updated());
	}

	@Test
	void bafogThreeSplitTransactionAndDoubleEntryInvariants() throws Exception {
		csvService.seedGermanStandardChartOfAccounts();

		AccountingAccount giro = accountRepo.findByFullNameIgnoreCase("Aktiva:Barvermögen:Girokonto").orElseThrow();
		AccountingAccount bafogGrant = accountRepo.findByFullNameIgnoreCase("Erträge:BAFöG").orElseThrow();
		AccountingAccount bafogLoan = accountRepo.findByFullNameIgnoreCase("Fremdkapital:Kredite:BAFöG").orElseThrow();
		AccountingAccount aktivaPlaceholder = accountRepo.findByFullNameIgnoreCase("Aktiva").orElseThrow();

		// 1. Placeholder posting must be rejected
		assertThrows(IllegalArgumentException.class, () -> accountingService.recordTransaction(
				LocalDate.now(), "Invalid placeholder", null, null, List.of(
						new SplitInput(aktivaPlaceholder.getId(), new BigDecimal("100.00"), null),
						new SplitInput(bafogGrant.getId(), new BigDecimal("-100.00"), null))));

		// 2. Unbalanced transaction must be rejected
		assertThrows(IllegalArgumentException.class, () -> accountingService.recordTransaction(
				LocalDate.now(), "Unbalanced", null, null, List.of(
						new SplitInput(giro.getId(), new BigDecimal("100.00"), null),
						new SplitInput(bafogGrant.getId(), new BigDecimal("-50.00"), null))));

		// 3. Record BAföG 50/50 3-split payout (+934.00 Giro, -467.00 Grant, -467.00 Loan)
		accountingService.recordTransaction(
				LocalDate.now(), "BAföG Dezember 2026", "BAF-12", null, List.of(
						new SplitInput(giro.getId(), new BigDecimal("934.00"), "Auszahlung"),
						new SplitInput(bafogGrant.getId(), new BigDecimal("-467.00"), "Zuschuss 50%"),
						new SplitInput(bafogLoan.getId(), new BigDecimal("-467.00"), "Darlehensanteil 50%")));

		LedgerSummary summary = accountingService.getLedgerSummary();
		assertEquals(0, new BigDecimal("934.00").compareTo(summary.totalAssets()));
		assertEquals(0, new BigDecimal("467.00").compareTo(summary.totalLiabilities()));
		assertEquals(0, new BigDecimal("467.00").compareTo(summary.netWorth()));
		assertEquals(0, new BigDecimal("467.00").compareTo(summary.monthIncome()));

		// 4. Verify UI routes (Finance Management tile, Accounting overview, Account Register, CSV export)
		mockMvc.perform(get("/finance-management"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("href=\"/accounting\"")));

		mockMvc.perform(get("/accounting"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("BAföG Dezember 2026")))
				.andExpect(content().string(containsString("Fremdkapital:Kredite:BAFöG")));

		mockMvc.perform(get("/accounting/accounts/" + giro.getId()))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("-- Split Transaction (3 splits) --")))
				.andExpect(content().string(containsString("934.00")));

		mockMvc.perform(get("/accounting/export-csv"))
				.andExpect(status().isOk())
				.andExpect(header().string("Content-Disposition", containsString("slm-accounts.csv")));

		// 5. Verify POST /accounting/transactions via MVC
		AccountingAccount groceries = accountRepo.findByFullNameIgnoreCase("Aufwendungen:Lebensmittel").orElseThrow();
		mockMvc.perform(post("/accounting/transactions")
				.with(csrf())
				.param("entryDate", LocalDate.now().toString())
				.param("description", "REWE Einkauf")
				.param("splitAccountId", groceries.getId().toString(), giro.getId().toString())
				.param("splitDebit", "42.50", "")
				.param("splitCredit", "", "42.50"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/accounting"));

		// 6. Verify MCP tools registration & execution
		Set<String> toolNames = Arrays.stream(slmMcpToolCallbackProvider.getToolCallbacks())
				.map(tc -> tc.getToolDefinition().name())
				.collect(Collectors.toSet());
		assertTrue(toolNames.contains("listAccountingAccounts"));
		assertTrue(toolNames.contains("getAccountingSummary"));
		assertTrue(toolNames.contains("recordLedgerTransfer"));
		assertTrue(toolNames.contains("recordMultiSplitTransaction"));

		List<Map<String, Object>> bafogAccounts = mcpAccountingTools.listAccountingAccounts(null, "bafög", false);
		assertEquals(2, bafogAccounts.size());

		Map<String, Object> mcpMulti = mcpAccountingTools.recordMultiSplitTransaction(
				"BAföG Januar 2027",
				"[{\"accountFullName\":\"Aktiva:Barvermögen:Girokonto\",\"amount\":934.00},"
						+ "{\"accountFullName\":\"Erträge:BAFöG\",\"amount\":-467.00},"
						+ "{\"accountFullName\":\"Fremdkapital:Kredite:BAFöG\",\"amount\":-467.00}]",
				LocalDate.now().toString(), null, null);
		assertEquals("SUCCESS", mcpMulti.get("status"));
	}
}
