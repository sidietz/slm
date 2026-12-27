package de.oberamsystems.slm.controller;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.CareInsuranceType;
import de.oberamsystems.slm.model.Employer;
import de.oberamsystems.slm.model.EmployerRepository;
import de.oberamsystems.slm.model.EmploymentType;
import de.oberamsystems.slm.model.HealthInsuranceType;
import de.oberamsystems.slm.model.PayType;
import de.oberamsystems.slm.model.PensionInsuranceType;
import de.oberamsystems.slm.model.SalaryPeriod;
import de.oberamsystems.slm.model.SpecialPayment;
import de.oberamsystems.slm.model.SpecialPaymentType;
import de.oberamsystems.slm.model.WorkingContract;
import de.oberamsystems.slm.service.InsurancePeriodService;
import de.oberamsystems.slm.service.WorkingContractService;

@Controller
@RequestMapping("/working-contracts")
public class WorkingContractController {

	private final WorkingContractService contractService;
	private final InsurancePeriodService insurancePeriodService;
	private final EmployerRepository employerRepo;

	public WorkingContractController(
			WorkingContractService contractService,
			InsurancePeriodService insurancePeriodService,
			EmployerRepository employerRepo) {
		this.contractService = contractService;
		this.insurancePeriodService = insurancePeriodService;
		this.employerRepo = employerRepo;
	}

	@GetMapping
	public String listContracts(Model model) {
		List<WorkingContract> contracts = contractService.listAllContracts();
		Map<UUID, List<SalaryPeriod>> periodsByContract = new LinkedHashMap<>();
		Map<UUID, List<SpecialPayment>> paymentsByContract = new LinkedHashMap<>();
		Map<UUID, SalaryPeriod> activePeriodByContract = new LinkedHashMap<>();

		for (WorkingContract c : contracts) {
			UUID id = c.getId();
			if (id != null) {
				periodsByContract.put(id, contractService.listSalaryPeriods(id));
				paymentsByContract.put(id, contractService.listSpecialPayments(id));
				contractService.findActiveSalaryPeriod(id).ifPresent(sp -> activePeriodByContract.put(id, sp));
			}
		}

		model.addAttribute("insurancePeriods", insurancePeriodService.listAllPeriods());
		model.addAttribute("contracts", contracts);
		model.addAttribute("periodsByContract", periodsByContract);
		model.addAttribute("paymentsByContract", paymentsByContract);
		model.addAttribute("activePeriodByContract", activePeriodByContract);
		model.addAttribute("employers", contractService.listEmployersSorted());
		model.addAttribute("employmentTypes", EmploymentType.values());
		model.addAttribute("payTypes", PayType.values());
		model.addAttribute("healthInsuranceTypes", HealthInsuranceType.values());
		model.addAttribute("careInsuranceTypes", CareInsuranceType.values());
		model.addAttribute("pensionInsuranceTypes", PensionInsuranceType.values());
		model.addAttribute("specialPaymentTypes", SpecialPaymentType.values());
		model.addAttribute("today", LocalDate.now(TimeZoneConfig.getZoneId()));
		return "working-contracts";
	}

	@PostMapping("/insurance-periods")
	public String addInsurancePeriod(
			@RequestParam String providerName,
			@RequestParam(defaultValue = "GKV") HealthInsuranceType healthInsuranceType,
			@RequestParam(required = false) @Nullable BigDecimal gkvZusatzbeitragPct,
			@RequestParam(required = false) @Nullable BigDecimal pkvMonthlyEmployee,
			@RequestParam(defaultValue = "GPV") CareInsuranceType careInsuranceType,
			@RequestParam(required = false) @Nullable BigDecimal ppvMonthlyEmployee,
			@RequestParam(required = false) @Nullable BigDecimal selfPaidStudentKvPvMonthly,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validFrom,
			@RequestParam(required = false) @Nullable String notes,
			RedirectAttributes redirectAttributes) {
		try {
			insurancePeriodService.addInsurancePeriod(
					providerName, healthInsuranceType, gkvZusatzbeitragPct, pkvMonthlyEmployee,
					careInsuranceType, ppvMonthlyEmployee, selfPaidStudentKvPvMonthly, validFrom, notes);
			redirectAttributes.addFlashAttribute("successMessage",
					"Activated health/care insurance '" + providerName.trim() + "' starting " + validFrom + ".");
		} catch (IllegalArgumentException e) {
			redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
		}
		return "redirect:/working-contracts";
	}

	@PostMapping("/insurance-periods/{id}/delete")
	public String deleteInsurancePeriod(@PathVariable UUID id, RedirectAttributes redirectAttributes) {
		insurancePeriodService.deleteInsurancePeriod(id);
		redirectAttributes.addFlashAttribute("successMessage", "Deleted insurance period.");
		return "redirect:/working-contracts";
	}

	@PostMapping
	public String createContract(
			@RequestParam Long employerId,
			@RequestParam String title,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
			@RequestParam(defaultValue = "REGULAR") EmploymentType employmentType,
			@RequestParam(defaultValue = "1") short taxClass,
			@RequestParam(defaultValue = "false") boolean minijobPauschalsteuer,
			@RequestParam(defaultValue = "false") boolean churchTax,
			@RequestParam(defaultValue = "BY") String federalState,
			@RequestParam(defaultValue = "0") short childrenCount,
			@RequestParam(defaultValue = "false") boolean childlessOver23,
			@RequestParam(defaultValue = "GRV") PensionInsuranceType pensionInsuranceType,
			@RequestParam(required = false) @Nullable BigDecimal weeklyHours,
			@RequestParam(required = false) @Nullable String notes,
			@RequestParam(defaultValue = "HOURLY") PayType payType,
			@RequestParam(required = false) @Nullable BigDecimal hourlyRate,
			@RequestParam(required = false) @Nullable BigDecimal monthlyGross,
			RedirectAttributes redirectAttributes) {
		try {
			Employer employer = employerRepo.findById(employerId)
					.orElseThrow(() -> new IllegalArgumentException("Employer not found: " + employerId));

			WorkingContract contract = new WorkingContract();
			contract.setEmployer(employer);
			contract.setTitle(title.trim());
			contract.setStartDate(startDate);
			contract.setActive(true);
			contract.setEmploymentType(employmentType);
			contract.setTaxClass(taxClass);
			contract.setMinijobPauschalsteuer(minijobPauschalsteuer);
			contract.setChurchTax(churchTax);
			contract.setFederalState(federalState);
			contract.setChildrenCount(childrenCount);
			contract.setChildlessOver23(childlessOver23);
			contract.setPensionInsuranceType(pensionInsuranceType);
			contract.setWeeklyHours(weeklyHours);
			contract.setNotes(notes);

			contractService.createContractWithInitialPeriod(contract, payType, hourlyRate, monthlyGross, "Initial salary period");
			redirectAttributes.addFlashAttribute("successMessage", "Created working contract '" + contract.getTitle() + "'.");
		} catch (IllegalArgumentException e) {
			redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
		}
		return "redirect:/working-contracts";
	}

	@PostMapping("/{id}/salary-periods")
	public String addSalaryPeriod(
			@PathVariable UUID id,
			@RequestParam PayType payType,
			@RequestParam(required = false) @Nullable BigDecimal hourlyRate,
			@RequestParam(required = false) @Nullable BigDecimal monthlyGross,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validFrom,
			@RequestParam(required = false) @Nullable String notes,
			RedirectAttributes redirectAttributes) {
		try {
			contractService.addSalaryPeriod(id, payType, hourlyRate, monthlyGross, validFrom, notes);
			redirectAttributes.addFlashAttribute("successMessage", "Added new active salary period starting " + validFrom + ".");
		} catch (IllegalArgumentException e) {
			redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
		}
		return "redirect:/working-contracts";
	}

	@PostMapping("/{id}/toggle-active")
	public String toggleActive(
			@PathVariable UUID id,
			@RequestParam boolean active,
			RedirectAttributes redirectAttributes) {
		contractService.setContractActive(id, active, active ? null : LocalDate.now(TimeZoneConfig.getZoneId()));
		redirectAttributes.addFlashAttribute("successMessage", active ? "Contract reactivated." : "Contract ended / deactivated.");
		return "redirect:/working-contracts";
	}

	@PostMapping("/{id}/special-payments")
	public String addSpecialPayment(
			@PathVariable UUID id,
			@RequestParam SpecialPaymentType paymentType,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paymentDate,
			@RequestParam BigDecimal grossAmount,
			@RequestParam(required = false) @Nullable BigDecimal overtimeHours,
			@RequestParam(defaultValue = "false") boolean einmalbezug,
			@RequestParam(required = false) @Nullable String description,
			RedirectAttributes redirectAttributes) {
		try {
			contractService.addSpecialPayment(id, paymentType, paymentDate, grossAmount, overtimeHours, einmalbezug, description);
			redirectAttributes.addFlashAttribute("successMessage", "Recorded " + paymentType.getDisplayName() + ".");
		} catch (IllegalArgumentException e) {
			redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
		}
		return "redirect:/working-contracts";
	}

	@PostMapping("/special-payments/{paymentId}/delete")
	public String deleteSpecialPayment(@PathVariable UUID paymentId, RedirectAttributes redirectAttributes) {
		contractService.deleteSpecialPayment(paymentId);
		redirectAttributes.addFlashAttribute("successMessage", "Deleted special payment.");
		return "redirect:/working-contracts";
	}
}
