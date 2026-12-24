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

import de.oberamsystems.slm.mcp.McpGiftTools;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingTransactionRepository;
import de.oberamsystems.slm.model.Gift;
import de.oberamsystems.slm.model.GiftDirection;
import de.oberamsystems.slm.model.GiftRepository;
import de.oberamsystems.slm.model.Human;
import de.oberamsystems.slm.model.HumanCategory;
import de.oberamsystems.slm.model.HumanRepository;
import de.oberamsystems.slm.service.AccountingBookService;
import de.oberamsystems.slm.service.AccountingService;
import de.oberamsystems.slm.service.AccountingService.SplitInput;
import de.oberamsystems.slm.service.GiftAccountingService;

@Transactional
public class GiftAccountingIT extends AbstractIntegrationTest {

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
	private HumanRepository humanRepo;
	@Autowired
	private GiftRepository giftRepo;
	@Autowired
	private GiftAccountingService giftAccountingService;
	@Autowired
	private McpGiftTools mcpGiftTools;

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
	void testGiftMappingBookingImportAndSafeDelete() throws Exception {
		AccountingBook book2038 = bookService.createEmptyBook(2038, "Gift IT 2038");
		AccountingAccount giro = createAccount(book2038, AccountType.ASSET, "Girokonto", "Aktiva:Barvermögen:Girokonto");
		AccountingAccount giftExp = createAccount(book2038, AccountType.EXPENSE, "Geschenke", "Aufwendungen:Geschenke");
		createAccount(book2038, AccountType.INCOME, "Geschenke", "Erträge:Geschenke");

		Human contact = new Human();
		contact.setFirstname("Anna");
		contact.setLastname("Muster");
		contact.setCategory(HumanCategory.FRIEND);
		contact = humanRepo.save(contact);

		// Verify default seeded mappings
		var mappings = giftAccountingService.getMappingsMap();
		assertEquals("Aufwendungen:Geschenke", mappings.get(GiftDirection.GIVEN).getAccountFullName());
		assertEquals("Erträge:Geschenke", mappings.get(GiftDirection.RECEIVED).getAccountFullName());

		// 1. Create GIVEN gift with bookInAccounting=true
		long txBefore = transactionRepo.count();
		mockMvc.perform(post("/gifts")
						.with(user("simon"))
						.with(csrf())
						.param("title", "LEGO Orchid")
						.param("direction", "GIVEN")
						.param("humanId", String.valueOf(contact.getId()))
						.param("occasion", "BIRTHDAY")
						.param("occasionYear", "2038")
						.param("status", "BOUGHT")
						.param("price", "49.99")
						.param("purchaseDate", "2038-05-10")
						.param("bookInAccounting", "true")
						.param("paymentAccountId", String.valueOf(giro.getId())))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/gifts"))
				.andExpect(flash().attributeExists("successMessage"));

		assertEquals(txBefore + 1, transactionRepo.count());
		Gift bookedGift = giftRepo.findByHumanIdOrderByOccasionYearDescOccasionDateDesc(Objects.requireNonNull(contact.getId())).getFirst();
		assertNotNull(bookedGift.getAccountingTransaction());
		UUID giftTxId = Objects.requireNonNull(bookedGift.getAccountingTransaction().getId());

		var loadedTx = transactionRepo.findById(giftTxId).orElseThrow();
		assertEquals(2, loadedTx.getSplits().size());
		assertTrue(loadedTx.getSplits().stream().anyMatch(
				s -> giftExp.getId().equals(s.getAccount().getId()) && s.getAmount().compareTo(new BigDecimal("49.99")) == 0));

		// 2. Book a gift expense directly in /accounting -> appears as unlinked gift split
		var directTx = accountingService.recordTransaction(LocalDate.of(2038, 12, 10), "Wine Bottle for Parents", null, "Xmas", List.of(
				new SplitInput(Objects.requireNonNull(giftExp.getId()), new BigDecimal("35.00"), "Xmas"),
				new SplitInput(Objects.requireNonNull(giro.getId()), new BigDecimal("-35.00"), null)));
		UUID directSplitId = directTx.getSplits().stream()
				.filter(s -> giftExp.getId().equals(s.getAccount().getId()))
				.findFirst().orElseThrow().getId();

		var unlinked = giftAccountingService.findUnlinkedAccountingSplits(2038);
		assertEquals(1, unlinked.size());
		assertEquals(GiftDirection.GIVEN, unlinked.getFirst().suggestedDirection());

		// 3. Import unlinked split via POST /gifts/import-from-accounting
		mockMvc.perform(post("/gifts/import-from-accounting")
						.with(user("simon"))
						.with(csrf())
						.param("splitId", String.valueOf(directSplitId))
						.param("humanId", String.valueOf(contact.getId()))
						.param("direction", "GIVEN")
						.param("occasion", "CHRISTMAS"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/gifts"))
				.andExpect(flash().attributeExists("successMessage"));

		assertTrue(giftAccountingService.findUnlinkedAccountingSplits(2038).isEmpty());

		// 4. GET /gifts renders both gifts and Booked badge
		mockMvc.perform(get("/gifts").with(user("simon")))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("LEGO Orchid")))
				.andExpect(content().string(containsString("Wine Bottle for Parents")))
				.andExpect(content().string(containsString("Booked")));

		// 5. Deleting a Gift preserves the linked AccountingTransaction
		mockMvc.perform(post("/gifts/" + bookedGift.getId() + "/delete")
						.with(user("simon"))
						.with(csrf()))
				.andExpect(status().is3xxRedirection());
		assertTrue(transactionRepo.existsById(giftTxId));

		// 6. MCP tools
		assertTrue(mcpGiftTools.listGiftAccountMappings().stream()
				.anyMatch(m -> "GIVEN".equals(m.get("direction")) && "Aufwendungen:Geschenke".equals(m.get("accountFullName"))));
	}
}
