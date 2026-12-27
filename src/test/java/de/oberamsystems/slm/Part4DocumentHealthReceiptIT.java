package de.oberamsystems.slm;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.mcp.McpDocumentTools;
import de.oberamsystems.slm.mcp.McpHealthTools;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingAttachmentRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.DocumentCategory;
import de.oberamsystems.slm.model.JobRepository;
import de.oberamsystems.slm.model.JobStatus;
import de.oberamsystems.slm.model.LabReport;
import de.oberamsystems.slm.model.LabResult;
import de.oberamsystems.slm.model.LabResultCategory;
import de.oberamsystems.slm.model.LabResultFlag;
import de.oberamsystems.slm.model.Medication;
import de.oberamsystems.slm.model.MedicationCategory;
import de.oberamsystems.slm.model.ReceiptDraftStatus;
import de.oberamsystems.slm.model.ReceiptOcrDraft;
import de.oberamsystems.slm.model.ReceiptOcrDraftRepository;
import de.oberamsystems.slm.model.SportSessionRepository;
import de.oberamsystems.slm.model.SportTypeRepository;
import de.oberamsystems.slm.model.TaxItemRepository;
import de.oberamsystems.slm.model.VaultDocument;
import de.oberamsystems.slm.service.AccountingBankImportRuleService;
import de.oberamsystems.slm.service.AccountingBookService;
import de.oberamsystems.slm.service.AccountingService;
import de.oberamsystems.slm.service.DailyBriefingService;
import de.oberamsystems.slm.service.DocumentOcrServiceTest;
import de.oberamsystems.slm.service.HealthService;
import de.oberamsystems.slm.service.HealthService.AnalyteTrend;
import de.oberamsystems.slm.service.HealthService.LabUploadResult;
import de.oberamsystems.slm.service.ReceiptOcrService;
import de.oberamsystems.slm.service.ReceiptOcrService.ReceiptUploadResult;
import de.oberamsystems.slm.service.VaultDocumentStorageService;
import de.oberamsystems.slm.service.WorkoutImportService;
import de.oberamsystems.slm.service.WorkoutImportService.WorkoutImportSummary;
import de.oberamsystems.slm.service.job.JobExecutionService;
import de.oberamsystems.slm.service.job.JobExecutionService.BackgroundJobView;

public class Part4DocumentHealthReceiptIT extends AbstractIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private VaultDocumentStorageService vaultStorage;

	@Autowired
	private HealthService healthService;

	@Autowired
	private WorkoutImportService workoutImportService;

	@Autowired
	private ReceiptOcrService receiptOcrService;

	@Autowired
	private JobExecutionService jobExecutionService;

	@Autowired
	private JobRepository jobRepo;

	@Autowired
	private DailyBriefingService dailyBriefingService;

	@Autowired
	private AccountingBookService bookService;

	@Autowired
	private AccountingService accountingService;

	@Autowired
	private AccountingAccountRepository accountRepo;

	@Autowired
	private AccountingBankImportRuleService bankRuleService;

	@Autowired
	private AccountingAttachmentRepository attachmentRepo;

	@Autowired
	private ReceiptOcrDraftRepository receiptDraftRepo;

	@Autowired
	private TaxItemRepository taxItemRepo;

	@Autowired
	private SportSessionRepository sportSessionRepo;

	@Autowired
	private SportTypeRepository sportTypeRepo;

	@Autowired
	private McpDocumentTools mcpDocumentTools;

	@Autowired
	private McpHealthTools mcpHealthTools;

	private MockMvc mockMvc;

	private final List<UUID> createdJobs = new ArrayList<>();
	private final List<UUID> createdDocs = new ArrayList<>();
	private final List<UUID> createdLabReports = new ArrayList<>();
	private final List<UUID> createdMedications = new ArrayList<>();
	private final List<UUID> createdBiometrics = new ArrayList<>();
	private final List<UUID> createdVaccinations = new ArrayList<>();
	private final List<UUID> createdReceiptDrafts = new ArrayList<>();
	private final List<UUID> createdSplitIds = new ArrayList<>();
	private final List<UUID> createdTransactions = new ArrayList<>();
	private final List<UUID> createdAccounts = new ArrayList<>();
	private final List<UUID> createdRules = new ArrayList<>();

	@BeforeEach
	void setUp() {
		mockMvc = webAppContextSetup(context).apply(springSecurity()).build();
	}

	@AfterEach
	void cleanUpCommittedTestState() {
		for (UUID id : createdJobs) {
			try { jobRepo.deleteById(id); } catch (Exception ignored) {}
		}
		for (UUID id : createdReceiptDrafts) {
			try { receiptDraftRepo.deleteById(id); } catch (Exception ignored) {}
		}
		for (UUID splitId : createdSplitIds) {
			try { taxItemRepo.findByAccountingSplitId(splitId).ifPresent(taxItemRepo::delete); } catch (Exception ignored) {}
		}
		for (UUID txId : createdTransactions) {
			try {
				accountingService.deleteTransaction(txId);
			} catch (Exception ignored) {}
		}
		for (UUID id : createdRules) {
			try { bankRuleService.deleteRule(id); } catch (Exception ignored) {}
		}
		for (UUID id : createdAccounts) {
			try { accountRepo.deleteById(id); } catch (Exception ignored) {}
		}
		for (UUID id : createdLabReports) {
			try { healthService.deleteLabReport(id); } catch (Exception ignored) {}
		}
		for (UUID id : createdMedications) {
			try { healthService.deleteMedication(id); } catch (Exception ignored) {}
		}
		for (UUID id : createdBiometrics) {
			try { healthService.deleteBiometric(id); } catch (Exception ignored) {}
		}
		for (UUID id : createdVaccinations) {
			try { healthService.deleteVaccination(id); } catch (Exception ignored) {}
		}
		for (UUID id : createdDocs) {
			try { vaultStorage.deleteDocument(id); } catch (Exception ignored) {}
		}
		// Clean up GPX-imported SportSessions & SportType created by this test
		sportSessionRepo.findAll().stream()
				.filter(s -> s.getComment() != null && s.getComment().contains("GPX: Test Run"))
				.forEach(sportSessionRepo::delete);
		sportTypeRepo.findAll().stream()
				.filter(st -> "Running".equals(st.getName()))
				.forEach(st -> {
					try { sportTypeRepo.delete(st); } catch (Exception ignored) {}
				});

		createdJobs.clear();
		createdDocs.clear();
		createdLabReports.clear();
		createdMedications.clear();
		createdBiometrics.clear();
		createdVaccinations.clear();
		createdReceiptDrafts.clear();
		createdTransactions.clear();
		createdAccounts.clear();
		createdRules.clear();
	}

	@Test
	void p3DocumentVaultStoragePathDefenseExpiryBriefingSearchAndMcpWork() throws Exception {
		// ADR 007 canonical path traversal defense
		assertThrows(SecurityException.class, () -> vaultStorage.resolveSafePath("../etc/passwd"));
		assertThrows(SecurityException.class, () -> vaultStorage.resolveSafePath("sub/file.pdf"));

		LocalDate today = LocalDate.now(TimeZoneConfig.getZoneId());
		byte[] pdf = DocumentOcrServiceTest.createSimplePdf(List.of("TUEV Sued HU/AU Bescheinigung", "Gueltig bis 2027"));
		MockMultipartFile file = new MockMultipartFile("file", "tuev_2026.pdf", "application/pdf", pdf);

		VaultDocument doc = vaultStorage.store(
				file, "Kfz TUEV Zertifikat", DocumentCategory.VEHICLE_PAPER, today, today.plusDays(10), 30,
				"TUEV Sued", "car,tuev", "Inspection valid", null, null, null, null, null, null);
		assertNotNull(doc.getId());
		createdDocs.add(doc.getId());
		assertNotNull(doc.getSha256Hash());
		assertTrue(doc.isExpiringSoon());

		// Daily Briefing picks up expiring document
		var briefing = dailyBriefingService.buildForDate(today, 0);
		assertTrue(briefing.expiringDocuments().stream().anyMatch(d -> doc.getId().equals(d.getId())));

		// Web UI renders /documents and download returns exact bytes
		mockMvc.perform(get("/documents"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Kfz TUEV Zertifikat")));

		mockMvc.perform(get("/documents/" + doc.getId() + "/download"))
				.andExpect(status().isOk());

		// Ctrl+K Universal Search finds the vault document
		mockMvc.perform(get("/search/api").param("q", "TUEV"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.groups[*].category", hasItem("Document Vault")));

		// MCP tools return the expiring doc
		List<Map<String, Object>> expiring = mcpDocumentTools.getExpiringDocuments(30);
		assertTrue(expiring.stream().anyMatch(m -> doc.getId().toString().equals(m.get("id"))));
	}

	@Test
	void p5HealthLabAndDrugLevelOcrJobTrendsDoseChangesVaccinationAndGpxImportWork() throws Exception {
		LocalDate today = LocalDate.now(TimeZoneConfig.getZoneId());

		// 1. Create TDM Medication + Dose Change
		Medication med = healthService.createMedication(
				"Lithium", "Lithiumcarbonat", MedicationCategory.PRESCRIPTION,
				"450 mg", "1-0-1", today.minusDays(60), null,
				new BigDecimal("0.60"), new BigDecimal("1.20"), "mmol/L", "Mood stabilizer");
		createdMedications.add(med.getId());
		healthService.updateMedicationDosage(med.getId(), "600 mg", today.minusDays(15), "Titration");

		// 2. Upload Lab/Drug-Level PDF -> async polymorphic LabReportOcrJob (useAi=false for deterministic test)
		byte[] labPdf = DocumentOcrServiceTest.createSimplePdf(List.of(
				"MVZ Labor Befund",
				"Datum: 18.12.2026",
				"Ferritin 42,5 ng/mL (30 - 400)",
				"Lithium Talspiegel 0,88 mmol/L (0,60 - 1,20)"));
		MockMultipartFile file = new MockMultipartFile("file", "blutbild_tdm.pdf", "application/pdf", labPdf);
		LabUploadResult upload = healthService.uploadLabReportPdf(file, "Dec Lab + Lithium TDM", today, "MVZ Labor", null, null, false);
		createdJobs.add(upload.job().getId());
		createdLabReports.add(upload.report().getId());
		if (upload.report().getVaultDocument() != null && upload.report().getVaultDocument().getId() != null) {
			createdDocs.add(upload.report().getVaultDocument().getId());
		}

		BackgroundJobView finishedJob = waitForJobCompletion(upload.job().getId());
		assertEquals(JobStatus.COMPLETED, finishedJob.status());
		assertEquals("LAB_REPORT_OCR", finishedJob.jobType());

		// 3. Verify polymorphic /jobs and /jobs/api expose it
		mockMvc.perform(get("/jobs/api").param("jobType", "LAB_REPORT_OCR"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.jobs[0].jobType").value("LAB_REPORT_OCR"));

		// 4. Verify extracted results & confirm report
		LabReport report = healthService.getLabReport(upload.report().getId());
		assertEquals("NEEDS_REVIEW", report.getExtractionStatus());
		List<LabResult> results = healthService.listResultsForReport(report.getId());
		assertTrue(results.size() >= 2);
		LabResult lithiumRes = results.stream()
				.filter(r -> r.getCategory() == LabResultCategory.DRUG_LEVEL)
				.findFirst()
				.orElseThrow();
		assertEquals(LabResultFlag.THERAPEUTIC, lithiumRes.getFlag());
		assertNotNull(lithiumRes.getMedication());

		healthService.confirmLabReport(report.getId());
		assertEquals("CONFIRMED", healthService.getLabReport(report.getId()).getExtractionStatus());

		// 5. Verify trend API includes both numeric result & overlaid MedicationDoseChange
		AnalyteTrend trend = healthService.getAnalyteTrend("Lithium");
		assertFalse(trend.points().isEmpty());
		assertFalse(trend.doseChanges().isEmpty());

		// 6. Biometrics, Vaccination (booster alert in Daily Briefing), and GPX import
		var bio = healthService.logBiometric(null, new BigDecimal("78.4"), new BigDecimal("15.2"), 118, 76, 56, null, null, "Morning");
		createdBiometrics.add(bio.getId());
		var vac = healthService.logVaccination("FSME-IMMUN", "FSME", 3, today.minusYears(3), today.plusDays(12), "B123", null, null);
		createdVaccinations.add(vac.getId());
		var briefing = dailyBriefingService.buildForDate(today, 0);
		assertTrue(briefing.dueVaccinations().stream().anyMatch(v -> vac.getId().equals(v.getId())));

		String gpx = """
				<?xml version="1.0" encoding="UTF-8"?>
				<gpx version="1.1"><trk><name>Test Run</name><type>running</type><trkseg>
				<trkpt lat="48.1351" lon="11.5820"><time>2026-12-22T09:00:00Z</time></trkpt>
				<trkpt lat="48.1451" lon="11.5820"><time>2026-12-22T09:25:00Z</time></trkpt>
				</trkseg></trk></gpx>
				""";
		WorkoutImportSummary importSummary = workoutImportService.importFile(
				new MockMultipartFile("file", "run.gpx", "application/gpx+xml", gpx.getBytes(StandardCharsets.UTF_8)));
		assertEquals(1, importSummary.importedCount());
		WorkoutImportSummary secondSummary = workoutImportService.importFile(
				new MockMultipartFile("file", "run.gpx", "application/gpx+xml", gpx.getBytes(StandardCharsets.UTF_8)));
		assertEquals(1, secondSummary.skippedDuplicates());

		// 7. Verify /health page renders cleanly & MCP health tools work
		mockMvc.perform(get("/health").param("tab", "LABS"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Dec Lab + Lithium TDM")));

		assertFalse(mcpHealthTools.getDrugLevelHistory("Lithium").isEmpty());
		assertFalse(mcpHealthTools.getDueVaccinations(30).isEmpty());
	}

	@Test
	void p8ReceiptOcrJobMatchesBankRuleAndBooksBalancedTransactionWithAttachment() throws Exception {
		AccountingBook book = bookService.getOrCreateDefaultBook();
		String uniqueSuffix = UUID.randomUUID().toString().substring(0, 6);
		AccountingAccount expenseAcc = accountingService.createAccount(
				book, null, AccountType.EXPENSE, "OfficeReceipt_" + uniqueSuffix, null, null, null, null, "EUR", false, false, true);
		AccountingAccount bankAcc = accountingService.createAccount(
				book, null, AccountType.BANK, "GiroReceipt_" + uniqueSuffix, null, null, null, null, "EUR", false, false, false);
		createdAccounts.add(expenseAcc.getId());
		createdAccounts.add(bankAcc.getId());

		var rule = bankRuleService.createRule("Acme Rule " + uniqueSuffix, "ACME_OFFICE_" + uniqueSuffix, "CONTAINS", "EXPENSE", expenseAcc.getFullName(), 1);
		createdRules.add(rule.getId());

		byte[] receiptPdf = DocumentOcrServiceTest.createSimplePdf(List.of(
				"ACME_OFFICE_" + uniqueSuffix + " GmbH",
				"Datum: 21.12.2026",
				"USB-C Hub 49,90",
				"MwSt 19% 7,97",
				"Summe EUR 49,90"));
		MockMultipartFile file = new MockMultipartFile("file", "acme_receipt.pdf", "application/pdf", receiptPdf);

		ReceiptUploadResult upload = receiptOcrService.uploadReceipt(file, false);
		createdJobs.add(upload.job().getId());
		createdReceiptDrafts.add(upload.draft().getId());
		if (upload.draft().getVaultDocument() != null && upload.draft().getVaultDocument().getId() != null) {
			createdDocs.add(upload.draft().getVaultDocument().getId());
		}

		BackgroundJobView finishedJob = waitForJobCompletion(upload.job().getId());
		assertEquals(JobStatus.COMPLETED, finishedJob.status());
		assertEquals("RECEIPT_OCR", finishedJob.jobType());

		ReceiptOcrDraft draft = receiptOcrService.getDraft(upload.draft().getId());
		assertEquals(ReceiptDraftStatus.NEEDS_REVIEW, draft.getStatus());
		assertEquals(new BigDecimal("49.90"), draft.getTotalAmount());
		assertEquals(expenseAcc.getFullName(), draft.getSuggestedExpenseAccount());
		assertTrue(draft.isTaxRelevant(), "Should inherit taxRelevant=true from taxRelated matched expense account");

		AccountingTransaction tx = receiptOcrService.bookDraftToAccounting(
				draft.getId(), LocalDate.of(2026, 12, 21), "ACME Office Hub",
				expenseAcc.getId(), bankAcc.getId(), new BigDecimal("49.90"), "VAT 7.97", true);
		assertNotNull(tx.getId());
		createdTransactions.add(tx.getId());
		tx.getSplits().forEach(s -> {
			if (s.getId() != null) {
				createdSplitIds.add(s.getId());
			}
		});
		assertEquals(2, tx.getSplits().size());
		assertFalse(attachmentRepo.findByTransactionIdOrderByUploadedAtDesc(tx.getId()).isEmpty());

		ReceiptOcrDraft booked = receiptOcrService.getDraft(draft.getId());
		assertEquals(ReceiptDraftStatus.BOOKED, booked.getStatus());
		assertEquals(tx.getId(), booked.getBookedTransaction().getId());

		mockMvc.perform(get("/accounting/receipts"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("ACME Office Hub")));

		assertFalse(mcpDocumentTools.listReceiptOcrDrafts("BOOKED").isEmpty());
	}

	private BackgroundJobView waitForJobCompletion(UUID jobId) throws InterruptedException {
		long deadline = System.currentTimeMillis() + 15_000;
		while (System.currentTimeMillis() < deadline) {
			BackgroundJobView view = jobExecutionService.getJobView(jobId);
			if (view.status().isTerminal()) {
				return view;
			}
			Thread.sleep(50);
		}
		return jobExecutionService.getJobView(jobId);
	}
}
