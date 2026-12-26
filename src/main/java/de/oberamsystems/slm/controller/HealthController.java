package de.oberamsystems.slm.controller;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.model.AppointmentRepository;
import de.oberamsystems.slm.model.DoctorRepository;
import de.oberamsystems.slm.model.DrugLevelTiming;
import de.oberamsystems.slm.model.HealthBiometric;
import de.oberamsystems.slm.model.LabReport;
import de.oberamsystems.slm.model.LabReportOcrJob;
import de.oberamsystems.slm.model.LabResult;
import de.oberamsystems.slm.model.LabResultCategory;
import de.oberamsystems.slm.model.LabResultFlag;
import de.oberamsystems.slm.model.Medication;
import de.oberamsystems.slm.model.MedicationCategory;
import de.oberamsystems.slm.service.HealthService;
import de.oberamsystems.slm.service.HealthService.AnalyteTrend;
import de.oberamsystems.slm.service.HealthService.LabUploadResult;
import de.oberamsystems.slm.service.WorkoutImportService;
import de.oberamsystems.slm.service.WorkoutImportService.WorkoutImportSummary;
import de.oberamsystems.slm.service.job.JobExecutionService;

@Controller
@RequestMapping("/health")
public class HealthController {

	private final HealthService healthService;
	private final WorkoutImportService workoutImportService;
	private final JobExecutionService jobExecutionService;
	private final DoctorRepository doctorRepo;
	private final AppointmentRepository appointmentRepo;

	public HealthController(
			HealthService healthService,
			WorkoutImportService workoutImportService,
			JobExecutionService jobExecutionService,
			DoctorRepository doctorRepo,
			AppointmentRepository appointmentRepo) {
		this.healthService = healthService;
		this.workoutImportService = workoutImportService;
		this.jobExecutionService = jobExecutionService;
		this.doctorRepo = doctorRepo;
		this.appointmentRepo = appointmentRepo;
	}

	@GetMapping
	public String healthHub(
			@RequestParam(required = false, defaultValue = "LABS") String tab,
			Model model) {
		List<LabReport> reports = healthService.listLabReports();
		Map<UUID, List<LabResult>> resultsByReport = new LinkedHashMap<>();
		for (LabReport r : reports) {
			if (r.getId() != null) {
				resultsByReport.put(r.getId(), healthService.listResultsForReport(r.getId()));
			}
		}

		List<Medication> medications = healthService.listMedications(false);
		Map<UUID, List<de.oberamsystems.slm.model.MedicationDoseChange>> doseChangesByMed = new LinkedHashMap<>();
		for (Medication m : medications) {
			if (m.getId() != null) {
				doseChangesByMed.put(m.getId(), healthService.listDoseChanges(m.getId()));
			}
		}

		model.addAttribute("activeTab", tab.toUpperCase(java.util.Locale.ROOT));
		model.addAttribute("labReports", reports);
		model.addAttribute("resultsByReport", resultsByReport);
		model.addAttribute("analyteSummaries", healthService.listAnalyteSummaries());
		model.addAttribute("drugLevels", healthService.listDrugLevels(null));
		model.addAttribute("medications", medications);
		model.addAttribute("doseChangesByMed", doseChangesByMed);
		model.addAttribute("biometrics", healthService.listBiometrics());
		model.addAttribute("vaccinations", healthService.listVaccinations());
		model.addAttribute("dueVaccinations", healthService.findDueVaccinations(30));
		model.addAttribute("jobsSnapshot", jobExecutionService.getQueueSnapshot(LabReportOcrJob.JOB_TYPE, null));

		model.addAttribute("labCategories", LabResultCategory.values());
		model.addAttribute("labFlags", LabResultFlag.values());
		model.addAttribute("drugTimings", DrugLevelTiming.values());
		model.addAttribute("medicationCategories", MedicationCategory.values());
		model.addAttribute("doctors", doctorRepo.findAll(Sort.by(Sort.Direction.ASC, "lastname")));
		model.addAttribute("appointments", appointmentRepo.findAll(Sort.by(Sort.Direction.DESC, "start")));
		return "health";
	}

	// ---- Lab Reports & Drug-Level PDF-OCR ----

	@PostMapping("/labs/upload")
	public String uploadLabReportPdf(
			@RequestParam("file") MultipartFile file,
			@RequestParam(required = false) @Nullable String title,
			@RequestParam(required = false) @Nullable LocalDate reportDate,
			@RequestParam(required = false) @Nullable String labName,
			@RequestParam(required = false) @Nullable Long doctorId,
			@RequestParam(required = false) @Nullable Long appointmentId,
			@RequestParam(required = false, defaultValue = "true") boolean useAi,
			RedirectAttributes redirectAttributes) {
		try {
			LabUploadResult res = healthService.uploadLabReportPdf(file, title, reportDate, labName, doctorId, appointmentId, useAi);
			redirectAttributes.addFlashAttribute("successMessage",
					"Lab report '" + res.report().getTitle() + "' uploaded and queued for PDF-OCR extraction (queue position #"
							+ Math.max(1, res.queuePosition()) + ").");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/health?tab=LABS";
	}

	@PostMapping("/labs/manual")
	public String createManualReport(
			@RequestParam String title,
			@RequestParam(required = false) @Nullable LocalDate reportDate,
			@RequestParam(required = false) @Nullable String labName,
			@RequestParam(required = false) @Nullable Long doctorId,
			@RequestParam(required = false) @Nullable String notes,
			RedirectAttributes redirectAttributes) {
		try {
			healthService.createManualLabReport(title, reportDate, labName, doctorId, notes);
			redirectAttributes.addFlashAttribute("successMessage", "Manual lab report created.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/health?tab=LABS";
	}

	@PostMapping("/labs/{reportId}/results")
	public String addLabResult(
			@PathVariable UUID reportId,
			@RequestParam String analyteName,
			@RequestParam(required = false) @Nullable LabResultCategory category,
			@RequestParam(required = false) @Nullable BigDecimal numericValue,
			@RequestParam(required = false) @Nullable String valueText,
			@RequestParam(required = false) @Nullable String unit,
			@RequestParam(required = false) @Nullable BigDecimal referenceMin,
			@RequestParam(required = false) @Nullable BigDecimal referenceMax,
			@RequestParam(required = false) @Nullable String referenceText,
			@RequestParam(required = false) @Nullable LabResultFlag flag,
			@RequestParam(required = false) @Nullable UUID medicationId,
			@RequestParam(required = false) @Nullable DrugLevelTiming doseTiming,
			@RequestParam(required = false) @Nullable BigDecimal hoursSinceLastDose,
			@RequestParam(required = false) @Nullable String notes,
			RedirectAttributes redirectAttributes) {
		try {
			healthService.addLabResult(reportId, analyteName, category, numericValue, valueText, unit,
					referenceMin, referenceMax, referenceText, flag, medicationId, doseTiming, hoursSinceLastDose, notes, true);
			redirectAttributes.addFlashAttribute("successMessage", "Lab result added.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/health?tab=LABS";
	}

	@PostMapping("/labs/{reportId}/confirm")
	public String confirmReport(@PathVariable UUID reportId, RedirectAttributes redirectAttributes) {
		try {
			healthService.confirmLabReport(reportId);
			redirectAttributes.addFlashAttribute("successMessage", "Lab report and all extracted results confirmed.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/health?tab=LABS";
	}

	@PostMapping("/labs/results/{resultId}/delete")
	public String deleteLabResult(@PathVariable UUID resultId, RedirectAttributes redirectAttributes) {
		healthService.deleteLabResult(resultId);
		redirectAttributes.addFlashAttribute("successMessage", "Lab result removed.");
		return "redirect:/health?tab=LABS";
	}

	@PostMapping("/labs/{reportId}/delete")
	public String deleteLabReport(@PathVariable UUID reportId, RedirectAttributes redirectAttributes) {
		healthService.deleteLabReport(reportId);
		redirectAttributes.addFlashAttribute("successMessage", "Lab report deleted.");
		return "redirect:/health?tab=LABS";
	}

	// ---- Medications & TDM ----

	@PostMapping("/medications")
	public String addMedication(
			@RequestParam String name,
			@RequestParam(required = false) @Nullable String activeIngredient,
			@RequestParam(required = false) @Nullable MedicationCategory category,
			@RequestParam String dosage,
			@RequestParam(required = false) @Nullable String frequency,
			@RequestParam(required = false) @Nullable LocalDate startDate,
			@RequestParam(required = false) @Nullable Long doctorId,
			@RequestParam(required = false) @Nullable BigDecimal tdmTargetMin,
			@RequestParam(required = false) @Nullable BigDecimal tdmTargetMax,
			@RequestParam(required = false) @Nullable String tdmUnit,
			@RequestParam(required = false) @Nullable String notes,
			RedirectAttributes redirectAttributes) {
		try {
			healthService.createMedication(name, activeIngredient, category, dosage, frequency, startDate,
					doctorId, tdmTargetMin, tdmTargetMax, tdmUnit, notes);
			redirectAttributes.addFlashAttribute("successMessage", "Medication '" + name + "' added.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/health?tab=MEDICATIONS";
	}

	@PostMapping("/medications/{id}/dosage")
	public String updateDosage(
			@PathVariable UUID id,
			@RequestParam String newDosage,
			@RequestParam(required = false) @Nullable LocalDate effectiveDate,
			@RequestParam(required = false) @Nullable String reason,
			RedirectAttributes redirectAttributes) {
		try {
			healthService.updateMedicationDosage(id, newDosage, effectiveDate, reason);
			redirectAttributes.addFlashAttribute("successMessage", "Dosage updated and logged in dose history.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/health?tab=MEDICATIONS";
	}

	@PostMapping("/medications/{id}/stop")
	public String stopMedication(@PathVariable UUID id, RedirectAttributes redirectAttributes) {
		healthService.stopMedication(id, null);
		redirectAttributes.addFlashAttribute("successMessage", "Medication marked as ended.");
		return "redirect:/health?tab=MEDICATIONS";
	}

	// ---- Biometrics ----

	@PostMapping("/biometrics")
	public String logBiometric(
			@RequestParam(required = false) @Nullable OffsetDateTime measuredAt,
			@RequestParam(required = false) @Nullable BigDecimal weightKg,
			@RequestParam(required = false) @Nullable BigDecimal bodyFatPct,
			@RequestParam(required = false) @Nullable Integer systolicBp,
			@RequestParam(required = false) @Nullable Integer diastolicBp,
			@RequestParam(required = false) @Nullable Integer restingHr,
			@RequestParam(required = false) @Nullable BigDecimal bloodGlucoseMgDl,
			@RequestParam(required = false) @Nullable BigDecimal bodyTempC,
			@RequestParam(required = false) @Nullable String notes,
			RedirectAttributes redirectAttributes) {
		try {
			healthService.logBiometric(measuredAt, weightKg, bodyFatPct, systolicBp, diastolicBp,
					restingHr, bloodGlucoseMgDl, bodyTempC, notes);
			redirectAttributes.addFlashAttribute("successMessage", "Biometric entry recorded.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/health?tab=BIOMETRICS";
	}

	@PostMapping("/biometrics/{id}/delete")
	public String deleteBiometric(@PathVariable UUID id, RedirectAttributes redirectAttributes) {
		healthService.deleteBiometric(id);
		redirectAttributes.addFlashAttribute("successMessage", "Biometric entry deleted.");
		return "redirect:/health?tab=BIOMETRICS";
	}

	// ---- Vaccinations ----

	@PostMapping("/vaccinations")
	public String logVaccination(
			@RequestParam String vaccineName,
			@RequestParam(required = false) @Nullable String diseaseTarget,
			@RequestParam(required = false) @Nullable Integer doseNumber,
			@RequestParam(required = false) @Nullable LocalDate administeredDate,
			@RequestParam(required = false) @Nullable LocalDate nextBoosterDate,
			@RequestParam(required = false) @Nullable String batchNumber,
			@RequestParam(required = false) @Nullable Long doctorId,
			@RequestParam(required = false) @Nullable String notes,
			RedirectAttributes redirectAttributes) {
		try {
			healthService.logVaccination(vaccineName, diseaseTarget, doseNumber, administeredDate,
					nextBoosterDate, batchNumber, doctorId, notes);
			redirectAttributes.addFlashAttribute("successMessage", "Vaccination logged.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/health?tab=VACCINATIONS";
	}

	@PostMapping("/vaccinations/{id}/delete")
	public String deleteVaccination(@PathVariable UUID id, RedirectAttributes redirectAttributes) {
		healthService.deleteVaccination(id);
		redirectAttributes.addFlashAttribute("successMessage", "Vaccination removed.");
		return "redirect:/health?tab=VACCINATIONS";
	}

	// ---- Workout Import ----

	@PostMapping("/workouts/import")
	public String importWorkouts(@RequestParam("file") MultipartFile file, RedirectAttributes redirectAttributes) {
		try {
			WorkoutImportSummary summary = workoutImportService.importFile(file);
			redirectAttributes.addFlashAttribute("successMessage",
					String.format("Imported %d workout(s) into Sport Sessions (%d parsed, %d duplicate(s) skipped).",
							summary.importedCount(), summary.parsedCount(), summary.skippedDuplicates()));
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/health?tab=WORKOUTS";
	}

	// ---- JSON Chart APIs ----

	@GetMapping("/api/trends/{analyteKey}")
	@ResponseBody
	public AnalyteTrend analyteTrend(@PathVariable String analyteKey) {
		return healthService.getAnalyteTrend(analyteKey);
	}

	@GetMapping("/api/biometrics")
	@ResponseBody
	public List<HealthBiometric> biometricsApi() {
		return healthService.listBiometrics();
	}
}
