package de.oberamsystems.slm.service.job;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import de.oberamsystems.slm.model.DrugLevelTiming;
import de.oberamsystems.slm.model.LabReport;
import de.oberamsystems.slm.model.LabReportOcrJob;
import de.oberamsystems.slm.model.LabReportOcrJobRepository;
import de.oberamsystems.slm.model.LabReportRepository;
import de.oberamsystems.slm.model.LabResult;
import de.oberamsystems.slm.model.LabResultCategory;
import de.oberamsystems.slm.model.LabResultFlag;
import de.oberamsystems.slm.model.LabResultRepository;
import de.oberamsystems.slm.model.Medication;
import de.oberamsystems.slm.model.MedicationRepository;
import de.oberamsystems.slm.model.VaultDocument;
import de.oberamsystems.slm.model.VaultDocumentRepository;
import de.oberamsystems.slm.service.DocumentOcrService;
import de.oberamsystems.slm.service.DocumentOcrService.ExtractedLabItem;
import de.oberamsystems.slm.service.DocumentOcrService.ExtractedLabReport;
import de.oberamsystems.slm.service.HealthService;
import de.oberamsystems.slm.service.VaultDocumentStorageService;

@Component
public class LabReportOcrJobHandler implements JobHandler<LabReportOcrJob> {

	private record Payload(
			UUID documentId,
			UUID labReportId,
			String filename,
			String contentType,
			boolean useAi,
			List<String> activeMedicationNames) {
	}

	private final LabReportOcrJobRepository jobRepo;
	private final LabReportRepository reportRepo;
	private final LabResultRepository resultRepo;
	private final MedicationRepository medicationRepo;
	private final VaultDocumentRepository documentRepo;
	private final VaultDocumentStorageService storageService;
	private final DocumentOcrService ocrService;
	private final @Nullable PlatformTransactionManager transactionManager;

	public LabReportOcrJobHandler(
			LabReportOcrJobRepository jobRepo,
			LabReportRepository reportRepo,
			LabResultRepository resultRepo,
			MedicationRepository medicationRepo,
			VaultDocumentRepository documentRepo,
			VaultDocumentStorageService storageService,
			DocumentOcrService ocrService,
			@Nullable PlatformTransactionManager transactionManager) {
		this.jobRepo = jobRepo;
		this.reportRepo = reportRepo;
		this.resultRepo = resultRepo;
		this.medicationRepo = medicationRepo;
		this.documentRepo = documentRepo;
		this.storageService = storageService;
		this.ocrService = ocrService;
		this.transactionManager = transactionManager;
	}

	@Override
	public Class<LabReportOcrJob> getJobClass() {
		return LabReportOcrJob.class;
	}

	@Override
	public String getJobType() {
		return LabReportOcrJob.JOB_TYPE;
	}

	@Override
	public JobOutcome execute(UUID jobId) throws Exception {
		@Nullable Payload payload = claimAndLoadPayload(jobId);
		if (payload == null) {
			throw new IllegalStateException("Lab report or document deleted before OCR started.");
		}
		VaultDocument doc = storageService.getDocument(payload.documentId());
		byte[] bytes = storageService.loadBytes(doc);

		// Transaction-free PDFBox / Tesseract / PaddleOCR / LLM extraction
		ExtractedLabReport extracted = ocrService.extractLabReport(
				bytes, payload.contentType(), payload.filename(), payload.activeMedicationNames(), payload.useAi());

		int savedCount = persistExtractedResults(jobId, payload, extracted);
		return JobOutcome.completed(String.format(
				"Extracted %d lab/drug-level result(s) via %s. Ready for review.",
				savedCount, extracted.extractionMode()));
	}

	@Override
	public void onFailed(UUID jobId, String errorMessage) {
		Runnable updater = () -> jobRepo.findWithDetailsById(jobId).ifPresent(j -> {
			LabReport rep = j.getLabReport();
			if (rep != null) {
				rep.setExtractionStatus("FAILED");
				reportRepo.save(rep);
			}
		});
		if (transactionManager != null) {
			new TransactionTemplate(transactionManager).executeWithoutResult(s -> updater.run());
		} else {
			updater.run();
		}
	}

	@Override
	public @Nullable String resolveResultUrl(LabReportOcrJob job) {
		return "/health?tab=LABS";
	}

	private @Nullable Payload claimAndLoadPayload(UUID jobId) {
		if (transactionManager != null) {
			Optional<Payload> opt = new TransactionTemplate(transactionManager)
					.execute(s -> Optional.ofNullable(doLoadPayload(jobId)));
			return opt != null ? opt.orElse(null) : null;
		}
		return doLoadPayload(jobId);
	}

	private @Nullable Payload doLoadPayload(UUID jobId) {
		LabReportOcrJob job = jobRepo.findWithDetailsById(jobId).orElse(null);
		if (job == null) {
			return null;
		}
		VaultDocument doc = job.getVaultDocument();
		LabReport report = job.getLabReport();
		UUID docId = doc != null ? doc.getId() : null;
		UUID reportId = report != null ? report.getId() : null;
		if (doc == null || report == null || docId == null || reportId == null) {
			return null;
		}
		report.setExtractionStatus("RUNNING");
		reportRepo.save(report);

		List<String> medNames = medicationRepo.findByEndDateIsNullOrderByNameAsc().stream()
				.map(Medication::getName)
				.toList();

		return new Payload(docId, reportId, doc.getOriginalFilename(), doc.getContentType(), job.isUseAi(), medNames);
	}

	private int persistExtractedResults(UUID jobId, Payload payload, ExtractedLabReport extracted) {
		if (transactionManager != null) {
			Integer count = new TransactionTemplate(transactionManager).execute(s -> doPersist(jobId, payload, extracted));
			return count != null ? count : 0;
		}
		return doPersist(jobId, payload, extracted);
	}

	private int doPersist(UUID jobId, Payload payload, ExtractedLabReport extracted) {
		if (extracted.extractedText() != null && !extracted.extractedText().isBlank()) {
			documentRepo.findById(payload.documentId()).ifPresent(doc -> {
				doc.setExtractedText(extracted.extractedText());
				documentRepo.save(doc);
			});
		}

		LabReport report = reportRepo.findById(payload.labReportId()).orElse(null);
		if (report == null) {
			return 0;
		}
		if (extracted.labName() != null && (report.getLabName() == null || report.getLabName().isBlank())) {
			report.setLabName(extracted.labName());
		}
		if (extracted.reportDate() != null) {
			report.setReportDate(extracted.reportDate());
		}

		List<Medication> allMeds = medicationRepo.findAllByOrderByNameAsc();
		int count = 0;
		for (ExtractedLabItem item : extracted.items()) {
			LabResultCategory cat = parseEnumOrDefault(LabResultCategory.class, item.category(), LabResultCategory.BLOOD_PANEL);
			Medication matchedMed = matchMedication(allMeds, item.matchedMedicationName(), item.analyteName());
			if (matchedMed != null && matchedMed.getTdmTargetMin() != null && cat == LabResultCategory.BLOOD_PANEL) {
				cat = LabResultCategory.DRUG_LEVEL;
			}
			DrugLevelTiming timing = parseEnumOrDefault(DrugLevelTiming.class, item.doseTiming(),
					cat == LabResultCategory.DRUG_LEVEL ? DrugLevelTiming.TROUGH : DrugLevelTiming.NOT_APPLICABLE);

			var refMin = item.referenceMin() != null ? item.referenceMin()
					: (matchedMed != null && cat == LabResultCategory.DRUG_LEVEL ? matchedMed.getTdmTargetMin() : null);
			var refMax = item.referenceMax() != null ? item.referenceMax()
					: (matchedMed != null && cat == LabResultCategory.DRUG_LEVEL ? matchedMed.getTdmTargetMax() : null);

			LabResultFlag parsedFlag = parseEnumOrDefault(LabResultFlag.class, item.flag(), LabResultFlag.UNKNOWN);
			if (parsedFlag == LabResultFlag.UNKNOWN) {
				parsedFlag = HealthService.computeFlag(item.numericValue(), refMin, refMax, cat);
			}

			LabResult r = new LabResult();
			r.setLabReport(report);
			r.setSampleDate(report.getReportDate());
			r.setCategory(cat);
			r.setAnalyteName(item.analyteName().trim());
			r.setAnalyteKey(HealthService.normalizeAnalyteKey(item.analyteName()));
			r.setNumericValue(item.numericValue());
			r.setValueText(item.valueText());
			r.setUnit(item.unit());
			r.setReferenceMin(refMin);
			r.setReferenceMax(refMax);
			r.setReferenceText(item.referenceText());
			r.setFlag(parsedFlag);
			r.setMedication(matchedMed);
			r.setDoseTiming(timing);
			r.setHoursSinceLastDose(item.hoursSinceLastDose());
			r.setConfirmed(false); // Requires user review & confirmation
			resultRepo.save(r);
			count++;
		}

		report.setExtractionStatus("NEEDS_REVIEW");
		reportRepo.save(report);

		final int finalCount = count;
		jobRepo.findById(jobId).ifPresent(j -> {
			j.setExtractionMode(extracted.extractionMode());
			j.setExtractedResultCount(finalCount);
			jobRepo.save(j);
		});
		return count;
	}

	private static @Nullable Medication matchMedication(
			List<Medication> meds, @Nullable String hintedName, String analyteName) {
		String h = hintedName != null ? hintedName.trim().toLowerCase(Locale.ROOT) : "";
		String a = analyteName.trim().toLowerCase(Locale.ROOT);
		for (Medication m : meds) {
			String mn = m.getName().toLowerCase(Locale.ROOT);
			String ing = m.getActiveIngredient() != null ? m.getActiveIngredient().toLowerCase(Locale.ROOT) : "";
			if (!h.isEmpty() && (mn.contains(h) || h.contains(mn) || (!ing.isEmpty() && ing.contains(h)))) {
				return m;
			}
			if ((mn.length() >= 4 && a.contains(mn)) || (ing.length() >= 4 && a.contains(ing))) {
				return m;
			}
		}
		return null;
	}

	private static <E extends Enum<E>> E parseEnumOrDefault(Class<E> type, @Nullable String raw, E fallback) {
		if (raw == null || raw.isBlank()) {
			return fallback;
		}
		try {
			return Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException ex) {
			return fallback;
		}
	}
}
