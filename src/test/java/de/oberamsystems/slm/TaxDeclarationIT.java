package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.mcp.McpTaxTools;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.TaxAnlageCode;
import de.oberamsystems.slm.model.TaxDocument;
import de.oberamsystems.slm.model.TaxDocumentRepository;
import de.oberamsystems.slm.model.TaxItem;
import de.oberamsystems.slm.model.TaxItemDirection;
import de.oberamsystems.slm.service.AccountingBookService;
import de.oberamsystems.slm.service.AccountingService;
import de.oberamsystems.slm.service.AccountingService.SplitInput;
import de.oberamsystems.slm.service.TaxItemService;

class TaxDeclarationIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	private MockMvc mockMvc;

	@Autowired
	private AccountingBookService bookService;

	@Autowired
	private AccountingAccountRepository accountRepo;

	@Autowired
	private AccountingService accountingService;

	@Autowired
	private TaxItemService taxItemService;

	@Autowired
	private TaxDocumentRepository taxDocumentRepo;

	@Autowired
	private McpTaxTools mcpTaxTools;

	@BeforeEach
	void setUp() {
		this.mockMvc = webAppContextSetup(context).apply(springSecurity()).build();
	}

	@Test
	@Transactional
	@WithMockUser(username = "simon", roles = { "USER" })
	void accountingSplitMarkingToTaxItemsPdfUploadAndAnnualDeclaration() throws Exception {
		AccountingBook book = bookService.getOrCreateDefaultBook();

		AccountingAccount bank = new AccountingAccount();
		bank.setBook(book);
		bank.setAccountType(AccountType.BANK);
		bank.setName("Girokonto");
		bank.setFullName("Aktiva:Girokonto");
		bank = accountRepo.saveAndFlush(bank);

		AccountingAccount office = new AccountingAccount();
		office.setBook(book);
		office.setAccountType(AccountType.EXPENSE);
		office.setName("Arbeitsmittel");
		office.setFullName("Aufwendungen:Arbeitsmittel");
		office = accountRepo.saveAndFlush(office);

		AccountingTransaction tx = accountingService.recordTransaction(
				LocalDate.of(2026, 3, 15),
				"INV-100",
				"ThinkPad Laptop",
				null,
				List.of(
						new SplitInput(office.getId(), new BigDecimal("1200.00"), "Work laptop"),
						new SplitInput(bank.getId(), new BigDecimal("-1200.00"), null)));

		AccountingSplit expenseSplit = tx.getSplits().stream()
				.filter(s -> s.getAccount().getAccountType() == AccountType.EXPENSE)
				.findFirst().orElseThrow();

		// 1. Toggle split tax_relevant via Accounting endpoint
		mockMvc.perform(post("/accounting/splits/" + expenseSplit.getId() + "/toggle-tax")
						.with(csrf())
						.param("taxRelevant", "true")
						.param("returnAccountId", office.getId().toString()))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/accounting/accounts/" + office.getId()));

		List<TaxItem> items2026 = taxItemService.listItems(2026, TaxItemDirection.EXPENSE);
		assertEquals(1, items2026.size());
		TaxItem laptopItem = items2026.get(0);
		assertEquals(0, new BigDecimal("1200.00").compareTo(laptopItem.getAmount()));

		// 2. Categorize item on /tax-items (Anlage N -> ARBEITSMITTEL, 50% deductible)
		mockMvc.perform(post("/tax-items/" + laptopItem.getId() + "/categorize")
						.with(csrf())
						.param("subcategoryCode", "ARBEITSMITTEL")
						.param("deductiblePct", "50")
						.param("year", "2026"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/tax-items?year=2026"));

		TaxItem categorized = taxItemService.listItems(2026, TaxItemDirection.EXPENSE).get(0);
		assertEquals(TaxAnlageCode.N.name(), categorized.getAnlageCode());
		assertEquals(0, new BigDecimal("600.00").compareTo(categorized.getEffectiveAmount()));

		// 3. Upload PDF receipt and verify download
		MockMultipartFile pdf = new MockMultipartFile(
				"file", "thinkpad-invoice.pdf", "application/pdf",
				"%PDF-1.4 sample invoice".getBytes(StandardCharsets.UTF_8));
		mockMvc.perform(multipart("/tax-items/" + laptopItem.getId() + "/document")
						.file(pdf)
						.with(csrf())
						.param("documentType", "INVOICE")
						.param("year", "2026"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/tax-items?year=2026"));

		TaxDocument doc = taxDocumentRepo.findByTaxItemId(laptopItem.getId()).orElseThrow();
		mockMvc.perform(get("/tax-items/documents/" + doc.getId() + "/download"))
				.andExpect(status().isOk())
				.andExpect(header().string("Content-Disposition", containsString("thinkpad-invoice.pdf")));

		// 4. Add manual annual gross salary & political donation via MCP, then verify /tax-declaration
		mcpTaxTools.createManualTaxItem("INCOME", "2026-12-31", new BigDecimal("48000.00"),
				"LOHNSTEUERBESCHEINIGUNG", "Annual Gross 2026", null, null);
		mcpTaxTools.createManualTaxItem("EXPENSE", "2026-06-01", new BigDecimal("200.00"),
				"SPENDEN_PARTEIEN", "Party Donation", null, null);

		mockMvc.perform(get("/tax-items").param("year", "2026"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("ThinkPad Laptop")));

		mockMvc.perform(get("/tax-declaration").param("year", "2026"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Anlage N")))
				.andExpect(content().string(containsString("Anlage R")))
				.andExpect(content().string(containsString("Anlage V")))
				.andExpect(content().string(containsString("Anlage AV")))
				.andExpect(content().string(containsString("Anlage Kind")))
				.andExpect(content().string(containsString("Anlage Unterhalt")))
				.andExpect(content().string(containsString("Anlage Außergewöhnliche Belastungen")))
				.andExpect(content().string(containsString("Anlage Sonderausgaben")));

		Map<String, Object> mcpDecl = mcpTaxTools.calculateAnnualTaxDeclaration(2026);
		assertEquals(2026, mcpDecl.get("taxYear"));
		assertEquals(0, new BigDecimal("100.00").compareTo((BigDecimal) mcpDecl.get("directTaxCreditsEur")));
		assertTrue(((BigDecimal) mcpDecl.get("festgesetzteEStEur")).compareTo(BigDecimal.ZERO) > 0);
	}

	@Test
	@Transactional
	@WithMockUser(username = "simon", roles = { "USER" })
	void uncategorizedOnlyFilterCheckboxAndMcpParity() throws Exception {
		TaxItem uncategorized = taxItemService.createManualItem(
				TaxItemDirection.EXPENSE, LocalDate.of(2026, 4, 10),
				new BigDecimal("85.00"), new BigDecimal("100.00"),
				"OTHER", "Uncategorized Desk Lamp", null);
		taxItemService.createManualItem(
				TaxItemDirection.EXPENSE, LocalDate.of(2026, 4, 11),
				new BigDecimal("120.00"), new BigDecimal("100.00"),
				"ARBEITSMITTEL", "Categorized Mechanical Keyboard", null);

		// 1. Default view shows both items and renders the unchecked filter checkbox
		mockMvc.perform(get("/tax-items").param("year", "2026"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("id=\"uncategorizedOnlyCheck\"")))
				.andExpect(content().string(containsString("Uncategorized Desk Lamp")))
				.andExpect(content().string(containsString("Categorized Mechanical Keyboard")));

		// 2. uncategorizedOnly=true shows only the uncategorized item
		mockMvc.perform(get("/tax-items")
						.param("year", "2026")
						.param("uncategorizedOnly", "true"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Uncategorized Desk Lamp")))
				.andExpect(content().string(org.hamcrest.Matchers.not(containsString("Categorized Mechanical Keyboard"))));

		// 3. MCP listTaxItems(..., true) returns only uncategorized items
		List<Map<String, Object>> mcpUncat = mcpTaxTools.listTaxItems(2026, null, true);
		assertEquals(1, mcpUncat.size());
		assertEquals("Uncategorized Desk Lamp", mcpUncat.get(0).get("description"));

		// 4. Categorizing inline preserves uncategorizedOnly=true on redirect and clears the backlog
		mockMvc.perform(post("/tax-items/" + uncategorized.getId() + "/categorize")
						.with(csrf())
						.param("subcategoryCode", "ARBEITSMITTEL")
						.param("deductiblePct", "100")
						.param("year", "2026")
						.param("direction", "ALL")
						.param("uncategorizedOnly", "true"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/tax-items?year=2026&uncategorizedOnly=true"));

		assertTrue(mcpTaxTools.listTaxItems(2026, null, true).isEmpty());
	}
}
