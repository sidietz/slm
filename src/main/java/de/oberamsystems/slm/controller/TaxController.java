package de.oberamsystems.slm.controller;

import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.model.TaxYearParameters;
import de.oberamsystems.slm.service.PayrollTaxService;
import de.oberamsystems.slm.service.PayrollTaxService.TaxSummaryReport;
import de.oberamsystems.slm.service.WorkingContractService;
import de.oberamsystems.slm.util.SalaryTimeRange;

@Controller
@RequestMapping("/tax")
public class TaxController {

	private final PayrollTaxService payrollTaxService;
	private final WorkingContractService contractService;

	public TaxController(PayrollTaxService payrollTaxService, WorkingContractService contractService) {
		this.payrollTaxService = payrollTaxService;
		this.contractService = contractService;
	}

	@GetMapping
	public String taxOverview(
			@RequestParam(name = "range", required = false) @Nullable String rangeParam,
			@RequestParam(name = "contractId", required = false) @Nullable UUID contractId,
			Model model) {

		SalaryTimeRange activeRange = SalaryTimeRange.fromParam(rangeParam);
		TaxSummaryReport report = payrollTaxService.calculateTaxSummary(activeRange, contractId);

		model.addAttribute("report", report);
		model.addAttribute("timeRanges", SalaryTimeRange.values());
		model.addAttribute("activeRange", activeRange.name());
		model.addAttribute("contracts", contractService.listAllContracts());
		model.addAttribute("selectedContractId", contractId);
		model.addAttribute("taxYearParameters", payrollTaxService.listAllTaxYearParameters());
		model.addAttribute("newTaxYearParams", new TaxYearParameters());

		return "tax";
	}

	@PostMapping("/parameters")
	public String saveTaxYearParameters(
			@ModelAttribute TaxYearParameters params,
			RedirectAttributes redirectAttributes) {
		payrollTaxService.saveTaxYearParameters(params);
		redirectAttributes.addFlashAttribute("successMessage",
				"Saved tax parameters for year " + params.getTaxYear() + ".");
		return "redirect:/tax";
	}
}
