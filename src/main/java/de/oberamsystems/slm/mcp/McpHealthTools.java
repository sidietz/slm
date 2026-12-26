package de.oberamsystems.slm.mcp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.model.HealthBiometric;
import de.oberamsystems.slm.model.LabReport;
import de.oberamsystems.slm.model.LabResult;
import de.oberamsystems.slm.model.Medication;
import de.oberamsystems.slm.model.MedicationCategory;
import de.oberamsystems.slm.model.Vaccination;
import de.oberamsystems.slm.service.HealthService;
import de.oberamsystems.slm.service.HealthService.AnalyteTrend;

@Service
public class McpHealthTools {

	private final HealthService healthService;

	public McpHealthTools(HealthService healthService) {
		this.healthService = healthService;
	}

	@Tool(description = "List medical lab and drug-level (Medikamentenspiegel/TDM) reports sorted by report date descending.")
	public List<Map<String, Object>> listLabReports() {
		return healthService.listLabReports().stream()
				.map(r -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", r.getId() != null ? r.getId().toString() : null);
					m.put("title", r.getTitle());
					m.put("reportDate", r.getReportDate().toString());
					m.put("labName", r.getLabName());
					m.put("extractionStatus", r.getExtractionStatus());
					m.put("resultCount", r.getId() != null ? healthService.listResultsForReport(r.getId()).size() : 0);
					return m;
				})
				.toList();
	}

	@Tool(description = "Get all extracted or manual biomarkers and drug levels inside a specific lab report UUID.")
	public Map<String, Object> getLabReportDetails(
			@ToolParam(description = "Lab report UUID (use listLabReports to look up)") String reportId) {
		UUID id = UUID.fromString(reportId.trim());
		LabReport r = healthService.getLabReport(id);
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("id", r.getId() != null ? r.getId().toString() : null);
		out.put("title", r.getTitle());
		out.put("reportDate", r.getReportDate().toString());
		out.put("labName", r.getLabName());
		out.put("extractionStatus", r.getExtractionStatus());
		out.put("results", healthService.listResultsForReport(id).stream().map(McpHealthTools::toLabResultMap).toList());
		return out;
	}

	@Tool(description = "Get longitudinal trend data for a biomarker or drug level (e.g. 'Vitamin D', 'Ferritin', 'TSH', 'Lithium'), including reference/therapeutic target window and medication dosage changes.")
	public Map<String, Object> getBiomarkerTrend(
			@ToolParam(description = "Analyte name or key (e.g. Ferritin, Vitamin D, Lithium, HbA1c)") String analyteQuery) {
		AnalyteTrend trend = healthService.getAnalyteTrend(analyteQuery);
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("analyteKey", trend.analyteKey());
		out.put("displayName", trend.displayName());
		out.put("category", trend.category().name());
		out.put("unit", trend.unit());
		out.put("referenceMin", trend.referenceMin());
		out.put("referenceMax", trend.referenceMax());
		out.put("points", trend.points());
		out.put("doseChanges", trend.doseChanges());
		return out;
	}

	@Tool(description = "List therapeutic drug-level (Medikamentenspiegel / TDM) measurements with trough/peak timing, hours post-dose, and therapeutic status.")
	public List<Map<String, Object>> getDrugLevelHistory(
			@ToolParam(description = "Optional medication or drug name filter (e.g. Lithium, Lamotrigin)", required = false) @Nullable String medicationName) {
		return healthService.listDrugLevels(medicationName).stream()
				.map(McpHealthTools::toLabResultMap)
				.toList();
	}

	@Tool(description = "Log a health biometric reading (weight, body fat, blood pressure, resting heart rate, blood glucose, body temperature).")
	public Map<String, Object> logBiometric(
			@ToolParam(description = "Weight in kg", required = false) @Nullable BigDecimal weightKg,
			@ToolParam(description = "Body fat percentage", required = false) @Nullable BigDecimal bodyFatPct,
			@ToolParam(description = "Systolic blood pressure (mmHg)", required = false) @Nullable Integer systolicBp,
			@ToolParam(description = "Diastolic blood pressure (mmHg)", required = false) @Nullable Integer diastolicBp,
			@ToolParam(description = "Resting heart rate (bpm)", required = false) @Nullable Integer restingHr,
			@ToolParam(description = "Blood glucose (mg/dL)", required = false) @Nullable BigDecimal bloodGlucoseMgDl,
			@ToolParam(description = "Optional notes", required = false) @Nullable String notes) {
		HealthBiometric saved = healthService.logBiometric(null, weightKg, bodyFatPct, systolicBp, diastolicBp,
				restingHr, bloodGlucoseMgDl, null, notes);
		return toBiometricMap(saved);
	}

	@Tool(description = "List recorded health biometric readings sorted newest first.")
	public List<Map<String, Object>> listBiometrics(
			@ToolParam(description = "Max entries to return (default 20)", required = false) @Nullable Integer limit) {
		int max = limit != null ? Math.max(1, Math.min(200, limit)) : 20;
		return healthService.listBiometrics().stream()
				.limit(max)
				.map(McpHealthTools::toBiometricMap)
				.toList();
	}

	@Tool(description = "List medications and supplements sorted alphabetically by name, with current dosage and TDM target ranges.")
	public List<Map<String, Object>> listMedications(
			@ToolParam(description = "If true, only list currently active medications", required = false) @Nullable Boolean activeOnly) {
		return healthService.listMedications(Boolean.TRUE.equals(activeOnly)).stream()
				.map(McpHealthTools::toMedicationMap)
				.toList();
	}

	@Tool(description = "Add a medication or supplement, optionally configuring a therapeutic drug monitoring (TDM) target range.")
	public Map<String, Object> addMedication(
			@ToolParam(description = "Medication or supplement name") String name,
			@ToolParam(description = "Dosage (e.g. '450 mg', '2000 IU')") String dosage,
			@ToolParam(description = "Active ingredient (e.g. Lithium)", required = false) @Nullable String activeIngredient,
			@ToolParam(description = "Category: PRESCRIPTION, OTC, or SUPPLEMENT", required = false) @Nullable String category,
			@ToolParam(description = "Schedule / frequency (e.g. '1-0-1', 'daily')", required = false) @Nullable String frequency,
			@ToolParam(description = "TDM target minimum (optional)", required = false) @Nullable BigDecimal tdmTargetMin,
			@ToolParam(description = "TDM target maximum (optional)", required = false) @Nullable BigDecimal tdmTargetMax,
			@ToolParam(description = "TDM unit (e.g. mmol/L, ng/mL)", required = false) @Nullable String tdmUnit) {
		MedicationCategory cat = category != null && !category.isBlank()
				? MedicationCategory.valueOf(category.trim().toUpperCase(Locale.ROOT))
				: MedicationCategory.PRESCRIPTION;
		Medication saved = healthService.createMedication(name, activeIngredient, cat, dosage, frequency,
				null, null, tdmTargetMin, tdmTargetMax, tdmUnit, null);
		return toMedicationMap(saved);
	}

	@Tool(description = "Update a medication's dosage and automatically log a MedicationDoseChange entry for drug-level trend correlation.")
	public Map<String, Object> updateMedicationDosage(
			@ToolParam(description = "Medication UUID (use listMedications to look up)") String medicationId,
			@ToolParam(description = "New dosage string (e.g. '600 mg')") String newDosage,
			@ToolParam(description = "Effective date YYYY-MM-DD (defaults to today)", required = false) @Nullable String effectiveDate,
			@ToolParam(description = "Optional reason for dosage adjustment", required = false) @Nullable String reason) {
		LocalDate date = effectiveDate != null && !effectiveDate.isBlank() ? LocalDate.parse(effectiveDate.trim()) : null;
		Medication updated = healthService.updateMedicationDosage(UUID.fromString(medicationId.trim()), newDosage, date, reason);
		return toMedicationMap(updated);
	}

	@Tool(description = "List all vaccinations in the Impfpass sorted by administered date descending.")
	public List<Map<String, Object>> listVaccinations() {
		return healthService.listVaccinations().stream().map(McpHealthTools::toVaccinationMap).toList();
	}

	@Tool(description = "Log a vaccination in the Impfpass with optional next booster reminder date.")
	public Map<String, Object> logVaccination(
			@ToolParam(description = "Vaccine name (e.g. FSME-IMMUN, Boostrix)") String vaccineName,
			@ToolParam(description = "Disease target (e.g. FSME, Tetanus/Diphtheria)", required = false) @Nullable String diseaseTarget,
			@ToolParam(description = "Dose number (e.g. 1, 2, 3)", required = false) @Nullable Integer doseNumber,
			@ToolParam(description = "Administered date YYYY-MM-DD (defaults to today)", required = false) @Nullable String administeredDate,
			@ToolParam(description = "Next booster due date YYYY-MM-DD (optional)", required = false) @Nullable String nextBoosterDate) {
		LocalDate adm = administeredDate != null && !administeredDate.isBlank() ? LocalDate.parse(administeredDate.trim()) : null;
		LocalDate boost = nextBoosterDate != null && !nextBoosterDate.isBlank() ? LocalDate.parse(nextBoosterDate.trim()) : null;
		Vaccination saved = healthService.logVaccination(vaccineName, diseaseTarget, doseNumber, adm, boost, null, null, null);
		return toVaccinationMap(saved);
	}

	@Tool(description = "Get overdue or upcoming vaccination boosters due within the specified days ahead (default 30 days).")
	public List<Map<String, Object>> getDueVaccinations(
			@ToolParam(description = "Days ahead window (default 30)", required = false) @Nullable Integer daysAhead) {
		int days = daysAhead != null ? Math.max(0, daysAhead) : 30;
		return healthService.findDueVaccinations(days).stream().map(McpHealthTools::toVaccinationMap).toList();
	}

	private static Map<String, Object> toLabResultMap(LabResult r) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", r.getId() != null ? r.getId().toString() : null);
		m.put("sampleDate", r.getSampleDate().toString());
		m.put("category", r.getCategory().name());
		m.put("analyteName", r.getAnalyteName());
		m.put("analyteKey", r.getAnalyteKey());
		m.put("numericValue", r.getNumericValue());
		m.put("valueText", r.getValueText());
		m.put("unit", r.getUnit());
		m.put("referenceMin", r.getReferenceMin());
		m.put("referenceMax", r.getReferenceMax());
		m.put("flag", r.getFlag().name());
		m.put("doseTiming", r.getDoseTiming().name());
		m.put("hoursSinceLastDose", r.getHoursSinceLastDose());
		m.put("medication", r.getMedication() != null ? r.getMedication().getName() : null);
		m.put("confirmed", r.isConfirmed());
		return m;
	}

	private static Map<String, Object> toBiometricMap(HealthBiometric b) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", b.getId() != null ? b.getId().toString() : null);
		m.put("measuredAt", b.getMeasuredAt().toString());
		m.put("weightKg", b.getWeightKg());
		m.put("bodyFatPct", b.getBodyFatPct());
		m.put("systolicBp", b.getSystolicBp());
		m.put("diastolicBp", b.getDiastolicBp());
		m.put("restingHr", b.getRestingHr());
		m.put("bloodGlucoseMgDl", b.getBloodGlucoseMgDl());
		m.put("notes", b.getNotes());
		return m;
	}

	private static Map<String, Object> toMedicationMap(Medication med) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", med.getId() != null ? med.getId().toString() : null);
		m.put("name", med.getName());
		m.put("activeIngredient", med.getActiveIngredient());
		m.put("category", med.getCategory().name());
		m.put("dosage", med.getDosage());
		m.put("frequency", med.getFrequency());
		m.put("active", med.isActive());
		m.put("tdmTargetMin", med.getTdmTargetMin());
		m.put("tdmTargetMax", med.getTdmTargetMax());
		m.put("tdmUnit", med.getTdmUnit());
		return m;
	}

	private static Map<String, Object> toVaccinationMap(Vaccination v) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", v.getId() != null ? v.getId().toString() : null);
		m.put("vaccineName", v.getVaccineName());
		m.put("diseaseTarget", v.getDiseaseTarget());
		m.put("doseNumber", v.getDoseNumber());
		m.put("administeredDate", v.getAdministeredDate().toString());
		m.put("nextBoosterDate", v.getNextBoosterDate() != null ? v.getNextBoosterDate().toString() : null);
		m.put("daysUntilBooster", v.getDaysUntilBooster());
		m.put("boosterOverdue", v.isBoosterOverdue());
		return m;
	}
}
