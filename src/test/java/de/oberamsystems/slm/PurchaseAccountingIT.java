package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.mcp.McpSpendTools;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.Purchase;
import de.oberamsystems.slm.model.PurchaseRepository;
import de.oberamsystems.slm.model.Vendor;
import de.oberamsystems.slm.model.VendorRepository;
import de.oberamsystems.slm.service.AccountingBookService;
import de.oberamsystems.slm.service.AccountingService;
import de.oberamsystems.slm.service.AccountingService.SplitInput;

@Transactional
public class PurchaseAccountingIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext webApplicationContext;
	@Autowired
	private AccountingBookService bookService;
	@Autowired
	private AccountingAccountRepository accountRepo;
	@Autowired
	private AccountingService accountingService;
	@Autowired
	private VendorRepository vendorRepo;
	@Autowired
	private PurchaseRepository purchaseRepo;
	@Autowired
	private McpSpendTools mcpSpendTools;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
	}

	private AccountingAccount createAccount(AccountingBook book, AccountType type, String name, String fullName) {
		AccountingAccount acc = new AccountingAccount();
		acc.setBook(book);
		acc.setAccountType(type);
		acc.setName(name);
		acc.setFullName(fullName);
		acc.setCurrency("EUR");
		return accountRepo.save(acc);
	}

	@Test
	void testPurchasesFiltersThresholdYearAccountAndLegacyArchive() throws Exception {
		AccountingBook book2033 = bookService.createEmptyBook(2033, "Purchases IT 2033");
		AccountingAccount giro33 = createAccount(book2033, AccountType.ASSET, "Girokonto", "Aktiva:Girokonto");
		AccountingAccount tech33 = createAccount(book2033, AccountType.EXPENSE, "Elektronik", "Aufwendungen:Elektronik");
		AccountingAccount food33 = createAccount(book2033, AccountType.EXPENSE, "Lebensmittel", "Aufwendungen:Lebensmittel");

		AccountingBook book2034 = bookService.createEmptyBook(2034, "Purchases IT 2034");
		AccountingAccount giro34 = createAccount(book2034, AccountType.ASSET, "Girokonto", "Aktiva:Girokonto");
		AccountingAccount tech34 = createAccount(book2034, AccountType.EXPENSE, "Elektronik", "Aufwendungen:Elektronik");

		// Small expense (< 100€) in 2033
		accountingService.recordTransaction(LocalDate.of(2033, 3, 10), "Coffee Beans", null, null, List.of(
				new SplitInput(Objects.requireNonNull(food33.getId()), new BigDecimal("24.50"), null),
				new SplitInput(Objects.requireNonNull(giro33.getId()), new BigDecimal("-24.50"), null)));

		// Large expense (>= 100€) in 2033
		accountingService.recordTransaction(LocalDate.of(2033, 5, 12), "4K Monitor", null, null, List.of(
				new SplitInput(Objects.requireNonNull(tech33.getId()), new BigDecimal("349.00"), "Home Office"),
				new SplitInput(Objects.requireNonNull(giro33.getId()), new BigDecimal("-349.00"), null)));

		// Refund (negative EXPENSE split) in 2033 - must not appear
		accountingService.recordTransaction(LocalDate.of(2033, 5, 20), "Monitor Cashback", null, null, List.of(
				new SplitInput(Objects.requireNonNull(tech33.getId()), new BigDecimal("-150.00"), null),
				new SplitInput(Objects.requireNonNull(giro33.getId()), new BigDecimal("150.00"), null)));

		// Large expense in 2034
		accountingService.recordTransaction(LocalDate.of(2034, 1, 15), "Workstation Laptop", null, null, List.of(
				new SplitInput(Objects.requireNonNull(tech34.getId()), new BigDecimal("1499.00"), null),
				new SplitInput(Objects.requireNonNull(giro34.getId()), new BigDecimal("-1499.00"), null)));

		// Legacy purchase
		Vendor v = vendorRepo.save(new Vendor(null, "Legacy Shop"));
		purchaseRepo.save(new Purchase(null, "Vintage Mechanical Keyboard", v, 129.0f, LocalDate.of(2022, 6, 1)));

		// 1. Default threshold (100€) for year 2033: shows 4K Monitor, hides Coffee Beans & Monitor Cashback
		mockMvc.perform(get("/purchases").with(user("simon")).param("year", "2033"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("4K Monitor")))
				.andExpect(content().string(not(containsString("Coffee Beans"))))
				.andExpect(content().string(not(containsString("Monitor Cashback"))))
				.andExpect(content().string(containsString("Vintage Mechanical Keyboard")));

		// 2. Custom threshold (20€) for year 2033: includes Coffee Beans as well
		mockMvc.perform(get("/purchases").with(user("simon")).param("year", "2033").param("minAmount", "20"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("4K Monitor")))
				.andExpect(content().string(containsString("Coffee Beans")));

		// 3. Account filter (food33) with threshold 20€: shows Coffee Beans, hides 4K Monitor
		mockMvc.perform(get("/purchases").with(user("simon"))
						.param("year", "2033")
						.param("minAmount", "20")
						.param("accountId", String.valueOf(food33.getId())))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Coffee Beans")))
				.andExpect(content().string(not(containsString("4K Monitor"))));

		// 4. All Years with default 100€ threshold: shows both 4K Monitor and Workstation Laptop
		mockMvc.perform(get("/purchases").with(user("simon")).param("year", "all"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("4K Monitor")))
				.andExpect(content().string(containsString("Workstation Laptop")));

		// 5. MCP listLargeExpenses respects threshold & fiscal year
		var mcp2033 = mcpSpendTools.listLargeExpenses(100.0, 2033, 20, false);
		assertEquals(1, mcp2033.size());
		assertEquals("4K Monitor", mcp2033.get(0).get("description"));
	}

	@Test
	void testExcludedExpenseAccountsToggleSyncAndRollover() throws Exception {
		AccountingBook book2035 = bookService.createEmptyBook(2035, "Excluded IT 2035");
		AccountingAccount giro35 = createAccount(book2035, AccountType.ASSET, "Girokonto", "Aktiva:Girokonto");
		createAccount(book2035, AccountType.EQUITY, "Anfangsbestand", "Eigenkapital:Anfangsbestand");
		AccountingAccount tech35 = createAccount(book2035, AccountType.EXPENSE, "Elektronik", "Aufwendungen:Elektronik");
		AccountingAccount abschreibung35 = createAccount(book2035, AccountType.EXPENSE,
				"Abschreibungen", "Aufwendungen:Sonstiges:Abschreibungen");
		AccountingAccount wertverlust35 = createAccount(book2035, AccountType.EXPENSE,
				"Wertverlust", "Aufwendungen:Fahrtkosten:Auto:Wertverlust");

		accountingService.recordTransaction(LocalDate.of(2035, 2, 1), "Studio Display", null, null, List.of(
				new SplitInput(Objects.requireNonNull(tech35.getId()), new BigDecimal("1599.00"), null),
				new SplitInput(Objects.requireNonNull(giro35.getId()), new BigDecimal("-1599.00"), null)));
		accountingService.recordTransaction(LocalDate.of(2035, 6, 30), "Laptop AfA 2035", null, null, List.of(
				new SplitInput(Objects.requireNonNull(abschreibung35.getId()), new BigDecimal("450.00"), null),
				new SplitInput(Objects.requireNonNull(giro35.getId()), new BigDecimal("-450.00"), null)));
		accountingService.recordTransaction(LocalDate.of(2035, 12, 31), "Car Depreciation 2035", null, null, List.of(
				new SplitInput(Objects.requireNonNull(wertverlust35.getId()), new BigDecimal("2000.00"), null),
				new SplitInput(Objects.requireNonNull(giro35.getId()), new BigDecimal("-2000.00"), null)));

		// Exclude both Abschreibungen and Wertverlust via POST /purchases/excluded-accounts
		mockMvc.perform(post("/purchases/excluded-accounts")
						.with(user("simon"))
						.with(csrf())
						.param("year", "2035")
						.param("minAmount", "100.00")
						.param("syncAcrossYears", "true")
						.param("excludedAccountIds", String.valueOf(abschreibung35.getId()))
						.param("excludedAccountIds", String.valueOf(wertverlust35.getId())))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/purchases?minAmount=100.00&year=2035"));

		// Default GET /purchases hides both excluded depreciation accounts
		mockMvc.perform(get("/purchases").with(user("simon")).param("year", "2035"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Studio Display")))
				.andExpect(content().string(not(containsString("Laptop AfA 2035"))))
				.andExpect(content().string(not(containsString("Car Depreciation 2035"))));

		// includeExcluded=true reveals them
		mockMvc.perform(get("/purchases").with(user("simon")).param("year", "2035").param("includeExcluded", "true"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Studio Display")))
				.andExpect(content().string(containsString("Laptop AfA 2035")))
				.andExpect(content().string(containsString("Car Depreciation 2035")));

		// MCP listLargeExpenses respects exclusion by default
		assertEquals(1, mcpSpendTools.listLargeExpenses(100.0, 2035, 20, false).size());
		assertEquals(3, mcpSpendTools.listLargeExpenses(100.0, 2035, 20, true).size());

		// Fiscal-year rollover 2035 -> 2036 preserves excludeFromPurchases on cloned accounts
		bookService.closeAndOpenNextYear(2035, null, true);
		AccountingBook book2036 = bookService.resolveBook(2036);
		AccountingAccount clonedAbschreibung = accountRepo
				.findByBookIdAndFullNameIgnoreCase(Objects.requireNonNull(book2036.getId()), "Aufwendungen:Sonstiges:Abschreibungen")
				.orElseThrow();
		AccountingAccount clonedWertverlust = accountRepo
				.findByBookIdAndFullNameIgnoreCase(Objects.requireNonNull(book2036.getId()), "Aufwendungen:Fahrtkosten:Auto:Wertverlust")
				.orElseThrow();
		assertTrue(clonedAbschreibung.isExcludeFromPurchases());
		assertTrue(clonedWertverlust.isExcludeFromPurchases());
	}
}
