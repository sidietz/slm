package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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

import de.oberamsystems.slm.mcp.McpSpendTools;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingScheduledTx;
import de.oberamsystems.slm.model.AccountingScheduledTxRepository;
import de.oberamsystems.slm.model.AccountingTemplate;
import de.oberamsystems.slm.model.AccountingTransactionRepository;
import de.oberamsystems.slm.model.Contract;
import de.oberamsystems.slm.model.ContractRepository;
import de.oberamsystems.slm.model.Contractor;
import de.oberamsystems.slm.model.ContractorRepository;
import de.oberamsystems.slm.model.ScheduleFrequency;
import de.oberamsystems.slm.service.AccountingBookService;
import de.oberamsystems.slm.service.AccountingScheduledService;
import de.oberamsystems.slm.service.AccountingTemplateService;
import de.oberamsystems.slm.service.AccountingTemplateService.TemplateLineInput;

@Transactional
public class ContractAccountingIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext webApplicationContext;
	@Autowired
	private AccountingBookService bookService;
	@Autowired
	private AccountingAccountRepository accountRepo;
	@Autowired
	private AccountingTemplateService templateService;
	@Autowired
	private AccountingScheduledService scheduledService;
	@Autowired
	private AccountingScheduledTxRepository scheduledRepo;
	@Autowired
	private AccountingTransactionRepository transactionRepo;
	@Autowired
	private ContractorRepository contractorRepo;
	@Autowired
	private ContractRepository contractRepo;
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
	void testLinkBookTerminateAndRolloverRelink() throws Exception {
		AccountingBook book2031 = bookService.createEmptyBook(2031, "Contract IT 2031");
		AccountingAccount giro = createAccount(book2031, AccountType.ASSET, "Girokonto", "Aktiva:Girokonto");
		AccountingAccount internetExp = createAccount(book2031, AccountType.EXPENSE, "Internet", "Aufwendungen:Internet");
		createAccount(book2031, AccountType.EQUITY, "Anfangsbestand", "Eigenkapital:Anfangsbestand");

		AccountingTemplate fixedTpl = templateService.createTemplate(
				book2031,
				"Fiber Monthly",
				"Telekom Fiber",
				null,
				List.of(
						new TemplateLineInput(Objects.requireNonNull(internetExp.getId()), null, new BigDecimal("49.95"), "Fiber"),
						new TemplateLineInput(Objects.requireNonNull(giro.getId()), null, new BigDecimal("-49.95"), "Bank")));

		assertEquals(new BigDecimal("49.95"), fixedTpl.getFixedTotalAmount());

		AccountingTemplate pctTpl = templateService.createTemplate(
				book2031,
				"Variable Sub",
				"Variable Sub Booking",
				null,
				List.of(
						new TemplateLineInput(Objects.requireNonNull(internetExp.getId()), new BigDecimal("100.0000"), null, "Var"),
						new TemplateLineInput(Objects.requireNonNull(giro.getId()), new BigDecimal("-100.0000"), null, "Bank")));

		Contractor contractor = contractorRepo.save(new Contractor(null, "Telekom IT"));

		// 1. Create active contract linked to fixedTpl via POST /contracts
		mockMvc.perform(post("/contracts")
						.with(user("simon"))
						.with(csrf())
						.param("title", "Fiber 250")
						.param("contractor", String.valueOf(contractor.getId()))
						.param("fee", "49.95")
						.param("startDate", "2031-01-01")
						.param("initialEndDate", "2033-01-01")
						.param("autoExtension", "true")
						.param("autoExtensionMonths", "1")
						.param("isActive", "true")
						.param("accountingTemplateId", String.valueOf(fixedTpl.getId())))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/contracts"));

		Contract fiber = contractRepo.findAll().stream()
				.filter(c -> "Fiber 250".equals(c.getTitle()))
				.findFirst()
				.orElseThrow();
		assertNotNull(fiber.getAccountingTemplate());
		assertEquals(fixedTpl.getId(), fiber.getAccountingTemplate().getId());

		// GET /contracts renders linked template badge
		mockMvc.perform(get("/contracts").with(user("simon")))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Fiber Monthly")));

		// 2. 1-click Book Now on fixed template
		long txBefore = transactionRepo.count();
		mockMvc.perform(post("/contracts/" + fiber.getId() + "/book")
						.with(user("simon"))
						.with(csrf()))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/contracts"))
				.andExpect(flash().attributeExists("successMessage"));
		assertEquals(txBefore + 1, transactionRepo.count());

		// 3. 1-click Book Now on percentage template via MCP tool
		Contract varContract = new Contract();
		varContract.setTitle("Cloud Plan");
		varContract.setContractor(contractor);
		varContract.setFee(25.00f);
		varContract.setStartDate(LocalDate.of(2031, 2, 1));
		varContract.setInitialEndDate(LocalDate.of(2032, 2, 1));
		varContract.setActive(true);
		varContract.setAccountingTemplate(pctTpl);
		varContract = contractRepo.save(varContract);

		var mcpBookRes = mcpSpendTools.bookContract(Objects.requireNonNull(varContract.getId()), "2031-03-01");
		assertEquals("SUCCESS", mcpBookRes.get("status"));
		assertEquals(txBefore + 2, transactionRepo.count());

		// 4. Create an active schedule on pctTpl, then terminate varContract -> schedule auto-deactivated
		AccountingScheduledTx sched = scheduledService.createSchedule(
				"Monthly Cloud",
				Objects.requireNonNull(pctTpl.getId()),
				new BigDecimal("25.00"),
				ScheduleFrequency.MONTHLY,
				LocalDate.of(2031, 4, 1),
				null,
				null);
		assertTrue(sched.isActive());

		mockMvc.perform(post("/contracts/" + varContract.getId() + "/terminate")
						.with(user("simon"))
						.with(csrf()))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/contracts"))
				.andExpect(flash().attributeExists("successMessage"));

		AccountingScheduledTx reloadedSched = scheduledRepo.findById(Objects.requireNonNull(sched.getId())).orElseThrow();
		assertFalse(reloadedSched.isActive());

		// 5. Fiscal-year rollover 2031 -> 2032 automatically re-links active Fiber contract to 2032 cloned template
		UUID oldTplId = Objects.requireNonNull(fixedTpl.getId());
		var rollover = bookService.closeAndOpenNextYear(2031, null, true);
		assertEquals(1, rollover.contractsRelinked());

		Contract fiberAfterRollover = contractRepo.findById(Objects.requireNonNull(fiber.getId())).orElseThrow();
		assertNotNull(fiberAfterRollover.getAccountingTemplate());
		assertNotEquals(oldTplId, fiberAfterRollover.getAccountingTemplate().getId());
		assertEquals(2032, fiberAfterRollover.getAccountingTemplate().getBook().getFiscalYear());

		// Inactive/terminated contract was NOT re-linked
		Contract varAfterRollover = contractRepo.findById(Objects.requireNonNull(varContract.getId())).orElseThrow();
		assertEquals(pctTpl.getId(), Objects.requireNonNull(varAfterRollover.getAccountingTemplate()).getId());
	}
}
