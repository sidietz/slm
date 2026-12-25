package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.mcp.McpAccountingTools;
import de.oberamsystems.slm.mcp.McpTaxTools;
import de.oberamsystems.slm.mcp.McpVehicleTools;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingScheduledTx;
import de.oberamsystems.slm.model.AccountingScheduledTxRepository;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.AccountingTransactionRepository;
import de.oberamsystems.slm.model.Car;
import de.oberamsystems.slm.model.CarRepository;
import de.oberamsystems.slm.model.CareInsuranceType;
import de.oberamsystems.slm.model.Employer;
import de.oberamsystems.slm.model.EmployerRepository;
import de.oberamsystems.slm.model.EmploymentType;
import de.oberamsystems.slm.model.FuelType;
import de.oberamsystems.slm.model.HealthInsuranceType;
import de.oberamsystems.slm.model.Manufacturer;
import de.oberamsystems.slm.model.ManufacturerRepository;
import de.oberamsystems.slm.model.PayType;
import de.oberamsystems.slm.model.PensionInsuranceType;
import de.oberamsystems.slm.model.Refueling;
import de.oberamsystems.slm.model.RefuelingRepository;
import de.oberamsystems.slm.model.ScheduleFrequency;
import de.oberamsystems.slm.model.SpecialPaymentType;
import de.oberamsystems.slm.model.Vendor;
import de.oberamsystems.slm.model.VendorRepository;
import de.oberamsystems.slm.model.WorkingContract;
import de.oberamsystems.slm.service.AccountingBankImportRuleService;
import de.oberamsystems.slm.service.AccountingBookService;
import de.oberamsystems.slm.service.AccountingCsvService;
import de.oberamsystems.slm.service.AccountingScheduledService;
import de.oberamsystems.slm.service.AccountingService;
import de.oberamsystems.slm.service.AccountingService.SplitInput;
import de.oberamsystems.slm.service.AccountingTemplateService;
import de.oberamsystems.slm.service.AccountingTemplateService.TemplateLineInput;
import de.oberamsystems.slm.service.AccountingTransactionCsvService;
import de.oberamsystems.slm.service.AccountingTransactionCsvService.ParsedBankRow;
import de.oberamsystems.slm.service.InsurancePeriodService;
import de.oberamsystems.slm.service.PayrollAccountingService;
import de.oberamsystems.slm.service.PayrollAccountingService.PayslipBookingResult;
import de.oberamsystems.slm.service.RefuelingAccountingService;
import de.oberamsystems.slm.service.WorkingContractService;

@Transactional
public class FinanceIntegrationsIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private AccountingCsvService csvService;

	@Autowired
	private AccountingBookService bookService;

	@Autowired
	private AccountingAccountRepository accountRepo;

	@Autowired
	private AccountingTransactionRepository txRepo;

	@Autowired
	private AccountingService accountingService;

	@Autowired
	private AccountingTemplateService templateService;

	@Autowired
	private AccountingScheduledService scheduledService;

	@Autowired
	private AccountingScheduledTxRepository scheduledRepo;

	@Autowired
	private AccountingBankImportRuleService bankImportRuleService;

	@Autowired
	private AccountingTransactionCsvService txCsvService;

	@Autowired
	private CarRepository carRepo;

	@Autowired
	private ManufacturerRepository manufacturerRepo;

	@Autowired
	private VendorRepository vendorRepo;

	@Autowired
	private RefuelingRepository refuelingRepo;

	@Autowired
	private RefuelingAccountingService refuelingAccountingService;

	@Autowired
	private EmployerRepository employerRepo;

	@Autowired
	private WorkingContractService workingContractService;

	@Autowired
	private InsurancePeriodService insurancePeriodService;

	@Autowired
	private PayrollAccountingService payrollAccountingService;

	@Autowired
	private McpVehicleTools mcpVehicleTools;

	@Autowired
	private McpTaxTools mcpTaxTools;

	@Autowired
	private McpAccountingTools mcpAccountingTools;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = webAppContextSetup(context).apply(springSecurity()).build();
		csvService.seedGermanStandardChartOfAccounts();
	}

	@Test
	void refuelingToAccountingBookingImportAndSpritmonitorAutoBookWorkEndToEnd() throws Exception {
		Manufacturer vw = manufacturerRepo.saveAndFlush(new Manufacturer(null, "Volkswagen", "DE", null));
		Vendor dealer = vendorRepo.saveAndFlush(new Vendor(null, "Autohaus Munich"));
		Car car = new Car();
		car.setName("VW Golf 8");
		car.setManufacturer(vw);
		car.setVendor(dealer);
		car = carRepo.saveAndFlush(car);
		Long carId = Objects.requireNonNull(car.getId());

		// 1. Create refueling via UI with bookInAccounting=true
		mockMvc.perform(post("/refuelings")
						.with(csrf())
						.param("carId", carId.toString())
						.param("fuelingDate", "2026-12-20T14:30")
						.param("liters", "42.50")
						.param("totalCost", "74.80")
						.param("fuelType", "SUPER_E10")
						.param("quickStationName", "Shell Munich")
						.param("bookInAccounting", "true"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/refuelings?carId=" + carId));

		List<Refueling> saved = refuelingRepo.findByCarIdOrderByFuelingDateDesc(carId);
		assertEquals(1, saved.size());
		UUID linkedTxId = saved.getFirst().getAccountingTransactionId();
		assertNotNull(linkedTxId, "Refueling should be linked to an AccountingTransaction");

		AccountingTransaction tx = txRepo.findById(linkedTxId).orElseThrow();
		assertEquals(2, tx.getSplits().size());
		assertTrue(tx.getSplits().stream().anyMatch(s ->
				s.getAccount().getFullName().equals("Aufwendungen:Fahrtkosten:Auto:Benzin")
						&& s.getAmount().compareTo(new BigDecimal("74.80")) == 0));

		// 2. Post an unlinked fuel transaction directly in Accounting and import it into /refuelings
		AccountingBook book = bookService.getOrCreateDefaultBook();
		UUID bookId = Objects.requireNonNull(book.getId());
		AccountingAccount benzin = accountRepo.findByBookIdAndFullNameIgnoreCase(bookId, "Aufwendungen:Fahrtkosten:Auto:Benzin").orElseThrow();
		AccountingAccount giro = accountRepo.findByBookIdAndFullNameIgnoreCase(bookId, "Aktiva:Barvermögen:Girokonto").orElseThrow();

		accountingService.recordTransaction(
				LocalDate.of(2026, 12, 21),
				"Aral Tankstelle",
				null,
				"Autobahn A9",
				List.of(
						new SplitInput(Objects.requireNonNull(benzin.getId()), new BigDecimal("68.50"), "Autobahn A9"),
						new SplitInput(Objects.requireNonNull(giro.getId()), new BigDecimal("-68.50"), null)));

		var unlinked = refuelingAccountingService.findUnlinkedAccountingSplits(2026);
		assertEquals(1, unlinked.size());
		assertEquals("Aral Tankstelle", unlinked.getFirst().description());

		mockMvc.perform(post("/refuelings/import-from-accounting")
						.with(csrf())
						.param("splitId", unlinked.getFirst().splitId().toString())
						.param("carId", carId.toString())
						.param("liters", "39.00")
						.param("fuelType", "SUPER_E10"))
				.andExpect(status().is3xxRedirection());

		assertEquals(0, refuelingAccountingService.findUnlinkedAccountingSplits(2026).size());

		// 3. Spritmonitor CSV import with bookInAccounting=true
		String csv = "Datum;Km-Stand;Teil-Km;Spritmenge;Kosten;Währung;Tankart;Reifen;Strecken;Fahrweise;Kraftstoff;Bemerkung\n"
				+ "22.12.2026;50100;650;40,00;70,00;EUR;1;1;;2;7;CSV fuel 1\n";
		MockMultipartFile csvFile = new MockMultipartFile(
				"file", "fuel.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
		mockMvc.perform(multipart("/refuelings/import")
						.file(csvFile)
						.param("carId", carId.toString())
						.param("bookInAccounting", "true")
						.with(csrf()))
				.andExpect(status().is3xxRedirection());

		List<Refueling> allRefuelings = refuelingRepo.findByCarIdOrderByFuelingDateDesc(carId);
		assertEquals(3, allRefuelings.size());
		assertTrue(allRefuelings.stream().allMatch(r -> r.getAccountingTransactionId() != null));

		// 4. MCP mapping tools
		assertFalse(mcpVehicleTools.listRefuelingAccountMappings().isEmpty());
		Map<String, Object> mapped = mcpVehicleTools.setRefuelingAccountMapping(
				FuelType.ELECTRIC.name(), "Aufwendungen:Fahrtkosten:Auto:Benzin", "Aktiva:Barvermögen:Girokonto");
		assertEquals("SUCCESS", mapped.get("status"));

		mockMvc.perform(get("/refuelings").param("carId", carId.toString()))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Booked")));
	}

	@Test
	void payrollMultiSplitBookingMarksTaxRelevantAndHandlesWerkstudentKvPvAndDuplicates() throws Exception {
		Employer employer = employerRepo.saveAndFlush(new Employer("Acme Tech GmbH"));

		insurancePeriodService.addInsurancePeriod(
				"Techniker Krankenkasse",
				HealthInsuranceType.GKV,
				new BigDecimal("2.45"),
				null,
				CareInsuranceType.GPV,
				null,
				new BigDecimal("140.00"),
				LocalDate.of(2026, 1, 1),
				"Default GKV");

		// 1. Regular full-time contract with Weihnachtsgeld in Dec 2026
		WorkingContract regularSpec = new WorkingContract();
		regularSpec.setEmployer(employer);
		regularSpec.setTitle("Software Engineer");
		regularSpec.setEmploymentType(EmploymentType.REGULAR);
		regularSpec.setTaxClass((short) 1);
		regularSpec.setFederalState("BY");
		regularSpec.setChurchTax(false);
		regularSpec.setChildrenCount((short) 0);
		regularSpec.setPensionInsuranceType(PensionInsuranceType.GRV);
		regularSpec.setMinijobPauschalsteuer(false);
		regularSpec.setStartDate(LocalDate.of(2026, 1, 1));
		regularSpec.setWeeklyHours(BigDecimal.valueOf(40));
		WorkingContract regular = workingContractService.createContractWithInitialPeriod(
				regularSpec, PayType.MONTHLY_FIXED, null, new BigDecimal("4500.00"), null);
		UUID regularId = Objects.requireNonNull(regular.getId());

		workingContractService.addSpecialPayment(
				regularId, SpecialPaymentType.WEIHNACHTSGELD, LocalDate.of(2026, 12, 15),
				new BigDecimal("500.00"), null, true, "Christmas bonus");

		PayslipBookingResult booked = payrollAccountingService.bookMonthlyPayslip(
				regularId, YearMonth.of(2026, 12), LocalDate.of(2026, 12, 30), true, true, false);

		assertNotNull(booked.payslipTransactionId());
		assertNull(booked.studentKvTransactionId(), "Regular employee has no separate self-paid student KV/PV");
		assertTrue(booked.splitsCreated() >= 6);
		assertTrue(booked.taxRelevantSplitsMarked() >= 5);

		AccountingTransaction tx = txRepo.findById(booked.payslipTransactionId()).orElseThrow();
		BigDecimal splitSum = tx.getSplits().stream()
				.map(AccountingSplit::getAmount)
				.reduce(BigDecimal.ZERO, BigDecimal::add);
		assertEquals(0, BigDecimal.ZERO.compareTo(splitSum), "Payslip multi-split transaction must balance to 0.00");
		assertTrue(tx.getSplits().stream().anyMatch(AccountingSplit::isTaxRelevant));

		// Duplicate month guard blocks double booking
		assertThrows(IllegalStateException.class, () ->
				payrollAccountingService.bookMonthlyPayslip(
						regularId, YearMonth.of(2026, 12), LocalDate.of(2026, 12, 30), true, true, false));

		// 2. Werkstudent contract with self-paid Student KV/PV -> separate 2-split transaction
		WorkingContract studentSpec = new WorkingContract();
		studentSpec.setEmployer(employer);
		studentSpec.setTitle("Working Student");
		studentSpec.setEmploymentType(EmploymentType.WERKSTUDENT);
		studentSpec.setTaxClass((short) 1);
		studentSpec.setFederalState("BY");
		studentSpec.setChurchTax(false);
		studentSpec.setChildrenCount((short) 0);
		studentSpec.setPensionInsuranceType(PensionInsuranceType.GRV);
		studentSpec.setMinijobPauschalsteuer(false);
		studentSpec.setStartDate(LocalDate.of(2026, 1, 1));
		studentSpec.setWeeklyHours(BigDecimal.valueOf(20));
		WorkingContract student = workingContractService.createContractWithInitialPeriod(
				studentSpec, PayType.MONTHLY_FIXED, null, new BigDecimal("1400.00"), null);
		UUID studentId = Objects.requireNonNull(student.getId());

		Map<String, Object> mcpRes = mcpTaxTools.bookMonthlyPayslipInAccounting(
				studentId.toString(), 2026, 11, "2026-11-30", true, true);
		assertEquals("SUCCESS", mcpRes.get("status"));
		assertNotNull(mcpRes.get("payslipTransactionId"));
		assertNotNull(mcpRes.get("studentKvTransactionId"), "Werkstudent should also book separate self-paid Student KV/PV");

		assertEquals(11, mcpTaxTools.listPayrollAccountMappings().size());

		mockMvc.perform(get("/tax").param("range", "THIS_MONTH"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Book Monthly Payslip")));
	}

	@Test
	void autoPostScheduledTransactionsRolloverAndBankCsvCategorizationRulesWork() throws Exception {
		AccountingBook book = bookService.getOrCreateDefaultBook();
		UUID bookId = Objects.requireNonNull(book.getId());
		AccountingAccount giro = accountRepo.findByBookIdAndFullNameIgnoreCase(bookId, "Aktiva:Barvermögen:Girokonto").orElseThrow();
		AccountingAccount food = accountRepo.findByBookIdAndFullNameIgnoreCase(bookId, "Aufwendungen:Lebensmittel").orElseThrow();
		AccountingAccount rent = accountRepo.findByBookIdAndFullNameIgnoreCase(bookId, "Aufwendungen:Wohnen:Miete").orElseThrow();
		AccountingAccount salary = accountRepo.findByBookIdAndFullNameIgnoreCase(bookId, "Erträge:Gehalt:Gehalt").orElseThrow();

		// 1. Auto-post vs. manual scheduled transactions
		var tpl = templateService.createTemplate(
				book, "Monthly Rent", "Apartment Rent", null,
				List.of(
						new TemplateLineInput(Objects.requireNonNull(rent.getId()), null, new BigDecimal("800.00"), "Rent"),
						new TemplateLineInput(Objects.requireNonNull(giro.getId()), null, new BigDecimal("-800.00"), null)));

		AccountingScheduledTx autoSched = scheduledService.createSchedule(
				"Auto Rent", Objects.requireNonNull(tpl.getId()), null,
				ScheduleFrequency.MONTHLY, LocalDate.of(2026, 12, 1), null, null, true);
		AccountingScheduledTx manualSched = scheduledService.createSchedule(
				"Manual Rent", Objects.requireNonNull(tpl.getId()), null,
				ScheduleFrequency.MONTHLY, LocalDate.of(2026, 12, 1), null, null, false);

		List<AccountingTransaction> autoPosted = scheduledService.postDueAutoSchedules(LocalDate.of(2026, 12, 25));
		assertEquals(1, autoPosted.size());
		assertEquals("Auto Rent", autoPosted.getFirst().getDescription());

		AccountingScheduledTx reloadedAuto = scheduledRepo.findById(Objects.requireNonNull(autoSched.getId())).orElseThrow();
		AccountingScheduledTx reloadedManual = scheduledRepo.findById(Objects.requireNonNull(manualSched.getId())).orElseThrow();
		assertEquals(LocalDate.of(2027, 1, 1), reloadedAuto.getNextRunDate());
		assertEquals(LocalDate.of(2026, 12, 1), reloadedManual.getNextRunDate(), "Manual schedule must not be auto-posted");

		// 2. Bank CSV categorization rules (CONTAINS + REGEX + direction)
		bankImportRuleService.createRule("REWE Groceries", "REWE", "CONTAINS", "EXPENSE", "Aufwendungen:Lebensmittel", 10);
		mcpAccountingTools.createBankImportRule("Salary Regex", "ACME.*GEHALT", "REGEX", "INCOME", "Erträge:Gehalt:Gehalt", 20);
		assertEquals(2, mcpAccountingTools.listBankImportRules().size());

		String bankCsv = "Buchungstag;Beguenstigter;Verwendungszweck;Betrag\n"
				+ "20.12.2026;REWE Markt GmbH;Einkauf;-45,90\n"
				+ "21.12.2026;REWE Pfand Refund;Gutschein;10,00\n"
				+ "22.12.2026;ACME Tech GmbH;Monatsgehalt 12/2026;3.200,00\n";

		List<ParsedBankRow> parsed = txCsvService.parseBankStatementCsv(
				new ByteArrayInputStream(bankCsv.getBytes(StandardCharsets.UTF_8)),
				Objects.requireNonNull(giro.getId()));

		assertEquals(3, parsed.size());
		// Row 0: negative REWE -> matches EXPENSE rule "REWE Groceries"
		assertEquals(food.getId(), parsed.get(0).suggestedCounterAccountId());
		assertEquals("REWE Groceries", parsed.get(0).matchedRuleName());
		// Row 1: positive REWE -> does NOT match EXPENSE-only rule
		assertNull(parsed.get(1).matchedRuleName());
		// Row 2: positive ACME Gehalt -> matches REGEX INCOME rule "Salary Regex"
		assertEquals(salary.getId(), parsed.get(2).suggestedCounterAccountId());
		assertEquals("Salary Regex", parsed.get(2).matchedRuleName());

		// 3. Fiscal-year rollover preserves autoPost flag
		bookService.closeAndOpenNextYear(2026, null, false);
		AccountingBook nextBook = bookService.resolveBook(2027);
		List<AccountingScheduledTx> rolledSchedules = scheduledService.listAll(Objects.requireNonNull(nextBook.getId()));
		assertTrue(rolledSchedules.stream().anyMatch(s -> "Auto Rent".equals(s.getName()) && s.isAutoPost()));
		assertTrue(rolledSchedules.stream().anyMatch(s -> "Manual Rent".equals(s.getName()) && !s.isAutoPost()));
	}
}
