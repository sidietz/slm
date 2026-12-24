package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.mcp.McpVehicleTools;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingTransactionRepository;
import de.oberamsystems.slm.model.Car;
import de.oberamsystems.slm.model.CarExpense;
import de.oberamsystems.slm.model.CarExpenseRepository;
import de.oberamsystems.slm.model.CarExpenseType;
import de.oberamsystems.slm.model.CarRepository;
import de.oberamsystems.slm.model.Manufacturer;
import de.oberamsystems.slm.model.ManufacturerRepository;
import de.oberamsystems.slm.model.Vendor;
import de.oberamsystems.slm.model.VendorRepository;
import de.oberamsystems.slm.service.AccountingBookService;
import de.oberamsystems.slm.service.AccountingService;
import de.oberamsystems.slm.service.AccountingService.SplitInput;
import de.oberamsystems.slm.service.CarExpenseAccountingService;

@Transactional
public class CarExpenseAccountingIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext webApplicationContext;
	@Autowired
	private AccountingBookService bookService;
	@Autowired
	private AccountingAccountRepository accountRepo;
	@Autowired
	private AccountingService accountingService;
	@Autowired
	private AccountingTransactionRepository transactionRepo;
	@Autowired
	private CarRepository carRepo;
	@Autowired
	private ManufacturerRepository manufacturerRepo;
	@Autowired
	private VendorRepository vendorRepo;
	@Autowired
	private CarExpenseRepository carExpenseRepo;
	@Autowired
	private CarExpenseAccountingService carExpenseAccountingService;
	@Autowired
	private McpVehicleTools mcpVehicleTools;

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
	void testCarExpenseMappingBookingImportAndSafeDelete() throws Exception {
		AccountingBook book2037 = bookService.createEmptyBook(2037, "CarExpense IT 2037");
		AccountingAccount giro = createAccount(book2037, AccountType.ASSET, "Girokonto", "Aktiva:Barvermögen:Girokonto");
		AccountingAccount versicherung = createAccount(book2037, AccountType.EXPENSE, "Versicherungen", "Aufwendungen:Fahrtkosten:Auto:Versicherungen");
		AccountingAccount tuev = createAccount(book2037, AccountType.EXPENSE, "TÜV", "Aufwendungen:Fahrtkosten:Auto:TÜV");

		Manufacturer mfg = new Manufacturer();
		mfg.setName("VW IT");
		mfg = manufacturerRepo.save(mfg);

		Vendor vendor = vendorRepo.save(new Vendor(null, "Autohaus IT"));

		Car car = new Car();
		car.setName("Golf VIII IT");
		car.setManufacturer(mfg);
		car.setVendor(vendor);
		car = carRepo.save(car);

		// Verify default seeded mapping includes INSPECTION -> Aufwendungen:Fahrtkosten:Auto:TÜV
		var mappings = carExpenseAccountingService.getMappingsMap();
		assertEquals("Aufwendungen:Fahrtkosten:Auto:TÜV", mappings.get(CarExpenseType.INSPECTION).getAccountFullName());
		assertEquals("Aufwendungen:Fahrtkosten:Auto:Versicherungen", mappings.get(CarExpenseType.INSURANCE).getAccountFullName());

		// 1. Log CarExpense with bookInAccounting=true via POST /car-expenses
		long txBefore = transactionRepo.count();
		mockMvc.perform(post("/car-expenses")
						.with(user("simon"))
						.with(csrf())
						.param("carId", String.valueOf(car.getId()))
						.param("expenseType", "INSPECTION")
						.param("expenseDate", "2037-04-15")
						.param("amount", "152.00")
						.param("odometer", "42500")
						.param("title", "HU/AU DEKRA")
						.param("bookInAccounting", "true")
						.param("paymentAccountId", String.valueOf(giro.getId())))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/car-expenses?carId=" + car.getId()))
				.andExpect(flash().attributeExists("successMessage"));

		assertEquals(txBefore + 1, transactionRepo.count());
		CarExpense savedTuev = carExpenseRepo.findByCarIdOrderByExpenseDateDesc(Objects.requireNonNull(car.getId())).getFirst();
		assertNotNull(savedTuev.getAccountingTransaction());
		UUID tuevTxId = Objects.requireNonNull(savedTuev.getAccountingTransaction().getId());

		// Verify splits on the created transaction debit TÜV (+152) and credit Giro (-152)
		var loadedTx = transactionRepo.findById(tuevTxId).orElseThrow();
		assertEquals(2, loadedTx.getSplits().size());
		assertTrue(loadedTx.getSplits().stream().anyMatch(
				s -> tuev.getId().equals(s.getAccount().getId()) && s.getAmount().compareTo(new BigDecimal("152.00")) == 0));

		// 2. Book an insurance expense directly in /accounting -> appears as unlinked car split
		var insTx = accountingService.recordTransaction(LocalDate.of(2037, 1, 5), "HUK KFZ Versicherung", null, "Annual", List.of(
				new SplitInput(Objects.requireNonNull(versicherung.getId()), new BigDecimal("680.00"), "Annual"),
				new SplitInput(Objects.requireNonNull(giro.getId()), new BigDecimal("-680.00"), null)));
		UUID insSplitId = insTx.getSplits().stream()
				.filter(s -> versicherung.getId().equals(s.getAccount().getId()))
				.findFirst().orElseThrow().getId();

		var unlinked = carExpenseAccountingService.findUnlinkedAccountingSplits(2037);
		assertEquals(1, unlinked.size());
		assertEquals(CarExpenseType.INSURANCE, unlinked.getFirst().suggestedExpenseType());

		// 3. Import unlinked split into Car Expenses via POST /car-expenses/import-from-accounting
		mockMvc.perform(post("/car-expenses/import-from-accounting")
						.with(user("simon"))
						.with(csrf())
						.param("splitId", String.valueOf(insSplitId))
						.param("carId", String.valueOf(car.getId()))
						.param("expenseType", "INSURANCE")
						.param("odometer", "41000"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/car-expenses?carId=" + car.getId()))
				.andExpect(flash().attributeExists("successMessage"));

		assertTrue(carExpenseAccountingService.findUnlinkedAccountingSplits(2037).isEmpty());

		// 4. GET /car-expenses renders both expenses and Booked badges
		mockMvc.perform(get("/car-expenses").with(user("simon")).param("carId", String.valueOf(car.getId())))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("HU/AU DEKRA")))
				.andExpect(content().string(containsString("HUK KFZ Versicherung")))
				.andExpect(content().string(containsString("Booked")));

		// 5. Deleting a CarExpense preserves the linked AccountingTransaction
		mockMvc.perform(post("/car-expenses/" + savedTuev.getId() + "/delete")
						.with(user("simon"))
						.with(csrf())
						.param("carId", String.valueOf(car.getId())))
				.andExpect(status().is3xxRedirection());
		assertTrue(transactionRepo.existsById(tuevTxId));

		// 6. MCP tools work cleanly
		assertTrue(mcpVehicleTools.listCarExpenseAccountMappings().stream()
				.anyMatch(m -> "INSPECTION".equals(m.get("expenseType"))));
	}
}
