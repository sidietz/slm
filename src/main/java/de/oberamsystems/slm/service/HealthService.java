package de.oberamsystems.slm.service;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AppointmentRepository;
import de.oberamsystems.slm.model.DoctorRepository;
import de.oberamsystems.slm.model.DocumentCategory;
import de.oberamsystems.slm.model.DrugLevelTiming;
import de.oberamsystems.slm.model.HealthBiometric;
import de.oberamsystems.slm.model.HealthBiometricRepository;
import de.oberamsystems.slm.model.Job;
import de.oberamsystems.slm.model.LabReport;
import de.oberamsystems.slm.model.LabReportOcrJob;
import de.oberamsystems.slm.model.LabReportRepository;
import de.oberamsystems.slm.model.LabResult;
import de.oberamsystems.slm.model.LabResultCategory;
import de.oberamsystems.slm.model.LabResultFlag;
import de.oberamsystems.slm.model.LabResultRepository;
import de.oberamsystems.slm.model.Medication;
import de.oberamsystems.slm.model.MedicationCategory;
import de.oberamsystems.slm.model.MedicationDoseChange;
import de.oberamsystems.slm.model.MedicationDoseChangeRepository;
import de.oberamsystems.slm.model.MedicationRepository;
import de.oberamsystems.slm.model.Vaccination;
import de.oberamsystems.slm.model.VaccinationRepository;
import de.oberamsystems.slm.model.VaultDocument;
import de.oberamsystems.slm.service.job.JobExecutionService;

@Service
public class HealthService {

	public record AnalyteSummary(
			String analyteKey,
			String displayName,
			LabResultCategory category,
			@Nullable String unit,
			int sampleCount,
			@Nullable LocalDate latestDate,
			String latestFormattedValue,
			LabResultFlag latestFlag) {
	}

	public record TrendPoint(
			LocalDate sampleDate,
			@Nullable BigDecimal numericValue,
			@Nullable String valueText,
			@Nullable String unit,
			LabResultFlag flag,
			DrugLevelTiming doseTiming,
			@Nullable BigDecimal hoursSinceLastDose,
			@Nullable String labName) {
	}

	public record DoseChangeMarker(
			LocalDate effectiveDate,
			String medicationName,
			@Nullable String previousDosage,
			String newDosage,
			@Nullable String reason) {
	}

	public record AnalyteTrend(
			String analyteKey,
			String displayName,
			LabResultCategory category,
			@Nullable String unit,
			@Nullable BigDecimal referenceMin,
			@Nullable BigDecimal referenceMax,
			List<TrendPoint> points,
			List<DoseChangeMarker> doseChanges) {
	}

	public record LabUploadResult(LabReport report, LabReportOcrJob job, int queuePosition) {
	}

	private final VaultDocumentStorageService vaultStorage;
	private final JobExecutionService jobExecutionService;
	private final LabReportRepository labReportRepo;
	private final LabResultRepository labResultRepo;
	private final MedicationRepository medicationRepo;
	private final MedicationDoseChangeRepository doseChangeRepo;
	private final HealthBiometricRepository biometricRepo;
	private final VaccinationRepository vaccinationRepo;
	private final DoctorRepository doctorRepo;
	private final AppointmentRepository appointmentRepo;

	public HealthService(
			VaultDocumentStorageService vaultStorage,
			JobExecutionService jobExecutionService,
			LabReportRepository labReportRepo,
			LabResultRepository labResultRepo,
			MedicationRepository medicationRepo,
			MedicationDoseChangeRepository doseChangeRepo,
			HealthBiometricRepository biometricRepo,
			VaccinationRepository vaccinationRepo,
			DoctorRepository doctorRepo,
			AppointmentRepository appointmentRepo) {
		this.vaultStorage = vaultStorage;
		this.jobExecutionService = jobExecutionService;
		this.labReportRepo = labReportRepo;
		this.labResultRepo = labResultRepo;
		this.medicationRepo = medicationRepo;
		this.doseChangeRepo = doseChangeRepo;
		this.biometricRepo = biometricRepo;
		this.vaccinationRepo = vaccinationRepo;
		this.doctorRepo = doctorRepo;
		this.appointmentRepo = appointmentRepo;
	}

	// ---- Lab Reports & Drug-Level PDF-OCR ----

	@Transactional
	public LabUploadResult uploadLabReportPdf(
			MultipartFile file,
			@Nullable String title,
			@Nullable LocalDate reportDate,
			@Nullable String labName,
			@Nullable Long doctorId,
			@Nullable Long appointmentId,
			boolean useAi) throws IOException {
		LocalDate effectiveDate = reportDate != null ? reportDate : LocalDate.now(TimeZoneConfig.getZoneId());
		VaultDocument vaultDoc = vaultStorage.store(
				file, title, DocumentCategory.MEDICAL_LAB, effectiveDate, null, 30,
				labName, "lab,medical", null, null, null, doctorId, appointmentId, null, null);

		LabReport report = new LabReport();
		report.setTitle(vaultDoc.getTitle());
		report.setReportDate(effectiveDate);
		report.setLabName(trimToNull(labName));
		report.setVaultDocument(vaultDoc);
		report.setExtractionStatus("QUEUED");
		if (doctorId != null) {
			doctorRepo.findById(doctorId).ifPresent(report::setDoctor);
		}
		if (appointmentId != null) {
			appointmentRepo.findById(appointmentId).ifPresent(report::setAppointment);
		}
		LabReport savedReport = labReportRepo.saveAndFlush(report);

		LabReportOcrJob job = new LabReportOcrJob();
		job.setVaultDocument(vaultDoc);
		job.setLabReport(savedReport);
		job.setUseAi(useAi);
		job.setQueueName(Job.QUEUE_LLM);
		job.setTitle("Lab OCR: " + savedReport.getTitle());
		JobExecutionService.EnqueuedJob<LabReportOcrJob> enqueued = jobExecutionService.enqueue(job);
		return new LabUploadResult(savedReport, enqueued.job(), enqueued.queuePosition());
	}

	@Transactional
	public LabReport createManualLabReport(
			String title,
			@Nullable LocalDate reportDate,
			@Nullable String labName,
			@Nullable Long doctorId,
			@Nullable String notes) {
		LabReport report = new LabReport();
		report.setTitle(title.trim());
		report.setReportDate(reportDate != null ? reportDate : LocalDate.now(TimeZoneConfig.getZoneId()));
		report.setLabName(trimToNull(labName));
		report.setExtractionStatus("MANUAL");
		report.setNotes(trimToNull(notes));
		if (doctorId != null) {
			doctorRepo.findById(doctorId).ifPresent(report::setDoctor);
		}
		return labReportRepo.save(report);
	}

	@Transactional
	public LabResult addLabResult(
			UUID labReportId,
			String analyteName,
			@Nullable LabResultCategory category,
			@Nullable BigDecimal numericValue,
			@Nullable String valueText,
			@Nullable String unit,
			@Nullable BigDecimal referenceMin,
			@Nullable BigDecimal referenceMax,
			@Nullable String referenceText,
			@Nullable LabResultFlag flag,
			@Nullable UUID medicationId,
			@Nullable DrugLevelTiming doseTiming,
			@Nullable BigDecimal hoursSinceLastDose,
			@Nullable String notes,
			boolean confirmed) {
		LabReport report = labReportRepo.findById(labReportId)
				.orElseThrow(() -> new IllegalArgumentException("Lab report not found: " + labReportId));

		LabResultCategory cat = category != null ? category : LabResultCategory.BLOOD_PANEL;
		Medication med = medicationId != null ? medicationRepo.findById(medicationId).orElse(null) : null;

		BigDecimal effectiveMin = referenceMin;
		BigDecimal effectiveMax = referenceMax;
		String effectiveUnit = trimToNull(unit);
		if (med != null && cat == LabResultCategory.DRUG_LEVEL) {
			if (effectiveMin == null) {
				effectiveMin = med.getTdmTargetMin();
			}
			if (effectiveMax == null) {
				effectiveMax = med.getTdmTargetMax();
			}
			if (effectiveUnit == null) {
				effectiveUnit = med.getTdmUnit();
			}
		}

		LabResultFlag resolvedFlag = flag != null && flag != LabResultFlag.UNKNOWN
				? flag
				: computeFlag(numericValue, effectiveMin, effectiveMax, cat);

		LabResult res = new LabResult();
		res.setLabReport(report);
		res.setSampleDate(report.getReportDate());
		res.setCategory(cat);
		res.setAnalyteName(analyteName.trim());
		res.setAnalyteKey(normalizeAnalyteKey(analyteName));
		res.setNumericValue(numericValue);
		res.setValueText(trimToNull(valueText));
		res.setUnit(effectiveUnit);
		res.setReferenceMin(effectiveMin);
		res.setReferenceMax(effectiveMax);
		res.setReferenceText(trimToNull(referenceText));
		res.setFlag(resolvedFlag);
		res.setMedication(med);
		res.setDoseTiming(doseTiming != null ? doseTiming
				: (cat == LabResultCategory.DRUG_LEVEL ? DrugLevelTiming.TROUGH : DrugLevelTiming.NOT_APPLICABLE));
		res.setHoursSinceLastDose(hoursSinceLastDose);
		res.setNotes(trimToNull(notes));
		res.setConfirmed(confirmed);
		return labResultRepo.save(res);
	}

	@Transactional
	public LabReport confirmLabReport(UUID labReportId) {
		LabReport report = labReportRepo.findById(labReportId)
				.orElseThrow(() -> new IllegalArgumentException("Lab report not found: " + labReportId));
		List<LabResult> results = labResultRepo.findByLabReportIdOrderByCategoryAscAnalyteNameAsc(labReportId);
		for (LabResult r : results) {
			r.setConfirmed(true);
			if (r.getFlag() == LabResultFlag.UNKNOWN) {
				r.setFlag(computeFlag(r.getNumericValue(), r.getReferenceMin(), r.getReferenceMax(), r.getCategory()));
			}
		}
		labResultRepo.saveAll(results);
		report.setExtractionStatus("CONFIRMED");
		return labReportRepo.save(report);
	}

	@Transactional
	public void deleteLabResult(UUID resultId) {
		labResultRepo.deleteById(resultId);
	}

	@Transactional
	public void deleteLabReport(UUID reportId) {
		labReportRepo.deleteById(reportId);
	}

	public List<LabReport> listLabReports() {
		return labReportRepo.findAllByOrderByReportDateDescCreatedAtDesc();
	}

	public LabReport getLabReport(UUID reportId) {
		return labReportRepo.findWithDetailsById(reportId)
				.orElseThrow(() -> new IllegalArgumentException("Lab report not found: " + reportId));
	}

	public List<LabResult> listResultsForReport(UUID reportId) {
		return labResultRepo.findByLabReportIdOrderByCategoryAscAnalyteNameAsc(reportId);
	}

	public List<AnalyteSummary> listAnalyteSummaries() {
		List<LabResult> all = labResultRepo.findAllByOrderBySampleDateDescAnalyteNameAsc();
		Map<String, List<LabResult>> byKey = new LinkedHashMap<>();
		for (LabResult r : all) {
			byKey.computeIfAbsent(r.getAnalyteKey(), k -> new ArrayList<>()).add(r);
		}
		List<AnalyteSummary> summaries = new ArrayList<>();
		for (Map.Entry<String, List<LabResult>> entry : byKey.entrySet()) {
			List<LabResult> group = entry.getValue();
			LabResult latest = group.get(0);
			summaries.add(new AnalyteSummary(
					entry.getKey(),
					latest.getAnalyteName(),
					latest.getCategory(),
					latest.getUnit(),
					group.size(),
					latest.getSampleDate(),
					latest.getFormattedValue(),
					latest.getFlag()));
		}
		summaries.sort(Comparator.comparing(AnalyteSummary::displayName, String.CASE_INSENSITIVE_ORDER));
		return summaries;
	}

	public AnalyteTrend getAnalyteTrend(String analyteQuery) {
		String key = normalizeAnalyteKey(analyteQuery);
		List<LabResult> points = labResultRepo.findByAnalyteKeyOrderBySampleDateAsc(key);
		if (points.isEmpty()) {
			// Fallback substring match on analyte name or key
			String needle = analyteQuery.trim().toLowerCase(Locale.ROOT);
			points = labResultRepo.findAllByOrderBySampleDateDescAnalyteNameAsc().stream()
					.filter(r -> r.getAnalyteName().toLowerCase(Locale.ROOT).contains(needle)
							|| r.getAnalyteKey().contains(needle))
					.sorted(Comparator.comparing(LabResult::getSampleDate))
					.toList();
		}
		if (points.isEmpty()) {
			return new AnalyteTrend(key, analyteQuery, LabResultCategory.BLOOD_PANEL, null, null, null, List.of(), List.of());
		}

		LabResult latest = points.get(points.size() - 1);
		Set<UUID> medIds = new LinkedHashSet<>();
		List<TrendPoint> trendPoints = new ArrayList<>();
		for (LabResult r : points) {
			if (r.getMedication() != null && r.getMedication().getId() != null) {
				medIds.add(r.getMedication().getId());
			}
			trendPoints.add(new TrendPoint(
					r.getSampleDate(),
					r.getNumericValue(),
					r.getValueText(),
					r.getUnit(),
					r.getFlag(),
					r.getDoseTiming(),
					r.getHoursSinceLastDose(),
					r.getLabReport() != null ? r.getLabReport().getLabName() : null));
		}

		List<DoseChangeMarker> doseChanges = new ArrayList<>();
		for (UUID medId : medIds) {
			Medication med = medicationRepo.findById(medId).orElse(null);
			String medName = med != null ? med.getName() : "Medication";
			for (MedicationDoseChange dc : doseChangeRepo.findByMedicationIdOrderByEffectiveDateAsc(medId)) {
				doseChanges.add(new DoseChangeMarker(
						dc.getEffectiveDate(), medName, dc.getPreviousDosage(), dc.getNewDosage(), dc.getReason()));
			}
		}
		doseChanges.sort(Comparator.comparing(DoseChangeMarker::effectiveDate));

		return new AnalyteTrend(
				latest.getAnalyteKey(),
				latest.getAnalyteName(),
				latest.getCategory(),
				latest.getUnit(),
				latest.getReferenceMin(),
				latest.getReferenceMax(),
				trendPoints,
				doseChanges);
	}

	public List<LabResult> listDrugLevels(@Nullable String medicationName) {
		List<LabResult> drugLevels = labResultRepo.findByCategoryOrderBySampleDateDescAnalyteNameAsc(LabResultCategory.DRUG_LEVEL);
		if (medicationName == null || medicationName.isBlank()) {
			return drugLevels;
		}
		String needle = medicationName.trim().toLowerCase(Locale.ROOT);
		return drugLevels.stream()
				.filter(r -> r.getAnalyteName().toLowerCase(Locale.ROOT).contains(needle)
						|| (r.getMedication() != null && r.getMedication().getName().toLowerCase(Locale.ROOT).contains(needle)))
				.toList();
	}

	// ---- Medications & Dosage History ----

	public List<Medication> listMedications(boolean activeOnly) {
		return activeOnly ? medicationRepo.findByEndDateIsNullOrderByNameAsc() : medicationRepo.findAllByOrderByNameAsc();
	}

	public List<MedicationDoseChange> listDoseChanges(UUID medicationId) {
		return doseChangeRepo.findByMedicationIdOrderByEffectiveDateDesc(medicationId);
	}

	@Transactional
	public Medication createMedication(
			String name,
			@Nullable String activeIngredient,
			@Nullable MedicationCategory category,
			String dosage,
			@Nullable String frequency,
			@Nullable LocalDate startDate,
			@Nullable Long doctorId,
			@Nullable BigDecimal tdmMin,
			@Nullable BigDecimal tdmMax,
			@Nullable String tdmUnit,
			@Nullable String notes) {
		Medication m = new Medication();
		m.setName(name.trim());
		m.setActiveIngredient(trimToNull(activeIngredient));
		m.setCategory(category != null ? category : MedicationCategory.PRESCRIPTION);
		m.setDosage(dosage.trim());
		m.setFrequency(trimToNull(frequency));
		m.setStartDate(startDate != null ? startDate : LocalDate.now(TimeZoneConfig.getZoneId()));
		m.setTdmTargetMin(tdmMin);
		m.setTdmTargetMax(tdmMax);
		m.setTdmUnit(trimToNull(tdmUnit));
		m.setNotes(trimToNull(notes));
		if (doctorId != null) {
			doctorRepo.findById(doctorId).ifPresent(m::setPrescribingDoctor);
		}
		return medicationRepo.save(m);
	}

	@Transactional
	public Medication updateMedicationDosage(
			UUID medicationId,
			String newDosage,
			@Nullable LocalDate effectiveDate,
			@Nullable String reason) {
		Medication med = medicationRepo.findById(medicationId)
				.orElseThrow(() -> new IllegalArgumentException("Medication not found: " + medicationId));
		String prev = med.getDosage();
		String cleanNew = newDosage.trim();
		med.setDosage(cleanNew);
		Medication saved = medicationRepo.save(med);

		MedicationDoseChange change = new MedicationDoseChange();
		change.setMedication(saved);
		change.setEffectiveDate(effectiveDate != null ? effectiveDate : LocalDate.now(TimeZoneConfig.getZoneId()));
		change.setPreviousDosage(prev);
		change.setNewDosage(cleanNew);
		change.setReason(trimToNull(reason));
		doseChangeRepo.save(change);
		return saved;
	}

	@Transactional
	public Medication stopMedication(UUID medicationId, @Nullable LocalDate endDate) {
		Medication med = medicationRepo.findById(medicationId)
				.orElseThrow(() -> new IllegalArgumentException("Medication not found: " + medicationId));
		med.setEndDate(endDate != null ? endDate : LocalDate.now(TimeZoneConfig.getZoneId()));
		return medicationRepo.save(med);
	}

	@Transactional
	public void deleteMedication(UUID medicationId) {
		medicationRepo.deleteById(medicationId);
	}

	// ---- Biometrics ----

	public List<HealthBiometric> listBiometrics() {
		return biometricRepo.findAllByOrderByMeasuredAtDesc();
	}

	@Transactional
	public HealthBiometric logBiometric(
			@Nullable OffsetDateTime measuredAt,
			@Nullable BigDecimal weightKg,
			@Nullable BigDecimal bodyFatPct,
			@Nullable Integer systolicBp,
			@Nullable Integer diastolicBp,
			@Nullable Integer restingHr,
			@Nullable BigDecimal bloodGlucoseMgDl,
			@Nullable BigDecimal bodyTempC,
			@Nullable String notes) {
		HealthBiometric b = new HealthBiometric();
		b.setMeasuredAt(measuredAt != null ? measuredAt : OffsetDateTime.now(TimeZoneConfig.getZoneId()));
		b.setWeightKg(weightKg);
		b.setBodyFatPct(bodyFatPct);
		b.setSystolicBp(systolicBp);
		b.setDiastolicBp(diastolicBp);
		b.setRestingHr(restingHr);
		b.setBloodGlucoseMgDl(bloodGlucoseMgDl);
		b.setBodyTempC(bodyTempC);
		b.setNotes(trimToNull(notes));
		return biometricRepo.save(b);
	}

	@Transactional
	public void deleteBiometric(UUID id) {
		biometricRepo.deleteById(id);
	}

	// ---- Vaccinations ----

	public List<Vaccination> listVaccinations() {
		return vaccinationRepo.findAllByOrderByAdministeredDateDesc();
	}

	public List<Vaccination> findDueVaccinations(int daysAhead) {
		LocalDate cutoff = LocalDate.now(TimeZoneConfig.getZoneId()).plusDays(Math.max(0, daysAhead));
		return vaccinationRepo.findBoostersDueUpTo(cutoff);
	}

	@Transactional
	public Vaccination logVaccination(
			String vaccineName,
			@Nullable String diseaseTarget,
			@Nullable Integer doseNumber,
			@Nullable LocalDate administeredDate,
			@Nullable LocalDate nextBoosterDate,
			@Nullable String batchNumber,
			@Nullable Long doctorId,
			@Nullable String notes) {
		Vaccination v = new Vaccination();
		v.setVaccineName(vaccineName.trim());
		v.setDiseaseTarget(trimToNull(diseaseTarget));
		v.setDoseNumber(doseNumber);
		v.setAdministeredDate(administeredDate != null ? administeredDate : LocalDate.now(TimeZoneConfig.getZoneId()));
		v.setNextBoosterDate(nextBoosterDate);
		v.setBatchNumber(trimToNull(batchNumber));
		v.setNotes(trimToNull(notes));
		if (doctorId != null) {
			doctorRepo.findById(doctorId).ifPresent(v::setDoctor);
		}
		return vaccinationRepo.save(v);
	}

	@Transactional
	public void deleteVaccination(UUID id) {
		vaccinationRepo.deleteById(id);
	}

	// ---- Pure Helpers (Canonical Analyte Keys & Clinical/TDM Flags) ----

	public static String normalizeAnalyteKey(@Nullable String raw) {
		if (raw == null || raw.isBlank()) {
			return "unknown";
		}
		String lower = raw.trim().toLowerCase(Locale.ROOT);
		if (lower.contains("25-oh") || lower.contains("vitamin d")) {
			return "vitamin_d_25oh";
		}
		if (lower.contains("vitamin b12") || lower.contains("cobalamin")) {
			return "vitamin_b12";
		}
		if (lower.contains("hba1c")) {
			return "hba1c";
		}
		if (lower.equals("tsh") || lower.startsWith("tsh ") || lower.contains("tsh basal")) {
			return "tsh";
		}
		if (lower.contains("ferritin")) {
			return "ferritin";
		}
		if (lower.contains("lithium")) {
			return "lithium";
		}
		if (lower.contains("lamotrigin")) {
			return "lamotrigine";
		}
		if (lower.contains("valproat") || lower.contains("valproic")) {
			return "valproate";
		}
		if (lower.contains("tacrolimus")) {
			return "tacrolimus";
		}
		if (lower.contains("carbamazepin")) {
			return "carbamazepine";
		}
		if (lower.contains("kreatinin") || lower.contains("creatinine")) {
			return "creatinine";
		}
		if (lower.equals("crp") || lower.startsWith("crp ") || lower.contains("c-reaktives")) {
			return "crp";
		}
		String slug = lower
				.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
				.replaceAll("[^a-z0-9]+", "_")
				.replaceAll("^_+|_+$", "");
		return slug.isEmpty() ? "unknown" : slug;
	}

	public static LabResultFlag computeFlag(
			@Nullable BigDecimal value,
			@Nullable BigDecimal min,
			@Nullable BigDecimal max,
			LabResultCategory category) {
		if (value == null || (min == null && max == null)) {
			return LabResultFlag.UNKNOWN;
		}
		boolean isDrug = category == LabResultCategory.DRUG_LEVEL;
		if (min != null && value.compareTo(min) < 0) {
			return isDrug ? LabResultFlag.SUBTHERAPEUTIC : LabResultFlag.LOW;
		}
		if (max != null && value.compareTo(max) > 0) {
			return isDrug ? LabResultFlag.SUPRATHERAPEUTIC : LabResultFlag.HIGH;
		}
		return isDrug ? LabResultFlag.THERAPEUTIC : LabResultFlag.NORMAL;
	}

	private static @Nullable String trimToNull(@Nullable String s) {
		if (s == null) {
			return null;
		}
		String t = s.trim();
		return t.isEmpty() ? null : t;
	}
}
