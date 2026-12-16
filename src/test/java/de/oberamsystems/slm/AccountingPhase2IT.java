package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.mcp.McpAccountingTools;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.ReconcileState;
import de.oberamsystems.slm.service.AccountingCsvService;
import de.oberamsystems.slm.service.AccountingService;
import de.oberamsystems.slm.service.AccountingTemplateService;

@Transactional
public class AccountingPhase2IT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private AccountingCsvService csvService;

	@Autowired
	private AccountingService accountingService;

	@Autowired
	private AccountingTemplateService templateService;

	@Autowired
	private AccountingAccountRepository accountRepo;

	@Autowired
	private McpAccountingTools mcpAccountingTools;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = webAppContextSetup(context).apply(springSecurity()).build();
	}

	@Test
	void bafogTemplateOddCentRoundingReportsReconciliationAndMcp() throws Exception {
		csvService.seedGermanStandardChartOfAccounts();

		// 1. Seed BAföG 50/50 preset and apply with odd-cent total 934.01 €
		var tpl = templateService.createBafogPreset();
		assertEquals("BAföG 50/50 Payout", tpl.getName());

		AccountingTransaction tx = templateService.applyTemplate(
				tpl.getId(), null, new BigDecimal("934.01"), LocalDate.now(), "BAföG Odd Cent Test", "BAF-01");
		BigDecimal splitSum = tx.getSplits().stream()
				.map(AccountingSplit::getAmount)
				.reduce(BigDecimal.ZERO, BigDecimal::add);
		assertEquals(0, BigDecimal.ZERO.compareTo(splitSum), "Odd-cent 50/50 split must still sum to exact 0.00");

		// 2. Book an expense via MCP & verify Financial Reports UI + MCP report
		mcpAccountingTools.recordLedgerTransfer(
				"REWE Groceries",
				"Aufwendungen:Lebensmittel",
				"Aktiva:Barvermögen:Girokonto",
				new BigDecimal("42.50"),
				LocalDate.now().toString(),
				"Weekly shop",
				null);

		mockMvc.perform(get("/accounting/reports").param("period", "MTD"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Balance Sheet")))
				.andExpect(content().string(containsString("Lebensmittel")));

		Map<String, Object> mcpReport = mcpAccountingTools.getFinancialReport("MTD", null, null);
		assertEquals(0, new BigDecimal("42.50").compareTo((BigDecimal) mcpReport.get("totalExpense")));

		// 3. Reconciliation cycle (NEW -> CLEARED -> finalize -> RECONCILED)
		AccountingAccount giro = accountRepo.findByFullNameIgnoreCase("Aktiva:Barvermögen:Girokonto").orElseThrow();
		AccountingSplit giroSplit = tx.getSplits().stream()
				.filter(sp -> giro.getId().equals(sp.getAccount().getId()))
				.findFirst().orElseThrow();
		assertEquals(ReconcileState.NEW, giroSplit.getReconcileState());

		mockMvc.perform(post("/accounting/splits/" + giroSplit.getId() + "/reconcile")
				.with(csrf())
				.param("returnAccountId", giro.getId().toString()))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/accounting/accounts/" + giro.getId()));

		var snap = accountingService.getReconciliationSnapshot(giro, LocalDate.now());
		assertEquals(1, snap.clearedCount());
		assertEquals(0, new BigDecimal("934.01").compareTo(snap.clearedBalance()));

		int finalized = accountingService.finalizeReconciliation(giro.getId(), LocalDate.now());
		assertEquals(1, finalized);
		assertEquals(0, accountingService.getReconciliationSnapshot(giro, LocalDate.now()).clearedCount());

		// 4. Cross-Ledger Search (subtree matching 'Aufwendungen') & Autocomplete API
		AccountingAccount aufwendungen = accountRepo.findByFullNameIgnoreCase("Aufwendungen").orElseThrow();
		mockMvc.perform(get("/accounting/ledger")
				.param("q", "REWE")
				.param("accountId", aufwendungen.getId().toString()))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("REWE Groceries")));

		mockMvc.perform(get("/accounting/api/suggestions").param("q", "rewe"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].description").value("REWE Groceries"));

		// 5. Transaction CSV Export & Bank Statement CSV Preview (with duplicate flag)
		mockMvc.perform(get("/accounting/export-transactions-csv"))
				.andExpect(status().isOk())
				.andExpect(header().string("Content-Disposition", containsString("slm-transactions.csv")))
				.andExpect(content().string(containsString("REWE Groceries")));

		String bankCsv = "Buchungstag;Beguenstigter;Verwendungszweck;Betrag\n"
				+ LocalDate.now() + ";REWE Markt;Wocheneinkauf;-42,50\n"
				+ LocalDate.now() + ";Bäckerei;Brötchen;-6,80\n";
		MockMultipartFile csvFile = new MockMultipartFile(
				"file", "sparkasse.csv", "text/csv", bankCsv.getBytes(StandardCharsets.UTF_8));
		mockMvc.perform(multipart("/accounting/import-transactions/preview")
				.file(csvFile)
				.param("targetAccountId", giro.getId().toString())
				.with(csrf()))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Possible duplicate")))
				.andExpect(content().string(containsString("Bäckerei")));

		// 6. Verify Phase 2 MCP tools
		assertFalse(mcpAccountingTools.listAccountingTemplates().isEmpty());
		List<Map<String, Object>> found = mcpAccountingTools.searchLedgerTransactions("REWE", "Aufwendungen", null, null, null, 10);
		assertEquals(1, found.size());
		Map<String, Object> mcpApplied = mcpAccountingTools.applyAccountingTemplate(
				"BAföG 50/50 Payout", new BigDecimal("934.00"), LocalDate.now().toString(), null, null);
		assertEquals("SUCCESS", mcpApplied.get("status"));
		assertTrue(((List<?>) mcpApplied.get("splits")).size() == 3);
	}

	@Test
	void createCustomSplitTemplatesViaUiModalOnAccountingAndScheduled() throws Exception {
		csvService.seedGermanStandardChartOfAccounts();
		AccountingAccount giro = accountRepo.findByFullNameIgnoreCase("Aktiva:Barvermögen:Girokonto").orElseThrow();
		AccountingAccount food = accountRepo.findByFullNameIgnoreCase("Aufwendungen:Lebensmittel").orElseThrow();

		// Both /accounting and /accounting/scheduled render the New Split Template modal
		mockMvc.perform(get("/accounting"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("id=\"newTemplateModal\"")))
				.andExpect(content().string(containsString("New Split Template")));

		mockMvc.perform(get("/accounting/scheduled"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("id=\"newTemplateModal\"")))
				.andExpect(content().string(containsString("New Split Template")));

		// Create a Fixed Amount (€) template from /accounting/scheduled using Debit/Credit inputs
		mockMvc.perform(post("/accounting/templates")
				.with(csrf())
				.param("name", "Weekly Groceries Fixed")
				.param("defaultDescription", "Wocheneinkauf")
				.param("mode", "FIXED")
				.param("returnTo", "/accounting/scheduled")
				.param("tplAccountId", food.getId().toString(), giro.getId().toString())
				.param("tplDebit", "75.00", "")
				.param("tplCredit", "", "75.00")
				.param("tplMemo", "Food", "Bank"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/accounting/scheduled"));

		assertTrue(templateService.listTemplates().stream()
				.anyMatch(t -> "Weekly Groceries Fixed".equals(t.getName()) && !t.isPercentageBased()));
	}
}
