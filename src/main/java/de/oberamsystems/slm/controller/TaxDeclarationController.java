package de.oberamsystems.slm.controller;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.TaxDeclaration;
import de.oberamsystems.slm.model.TaxFilingStatus;
import de.oberamsystems.slm.service.AnnualTaxDeclarationService;
import de.oberamsystems.slm.service.AnnualTaxDeclarationService.AnnualTaxResult;
import de.oberamsystems.slm.service.TaxItemService;

@Controller
@RequestMapping("/tax-declaration")
public class TaxDeclarationController {

	private final AnnualTaxDeclarationService declarationService;
	private final TaxItemService taxItemService;

	public TaxDeclarationController(AnnualTaxDeclarationService declarationService, TaxItemService taxItemService) {
		this.declarationService = declarationService;
		this.taxItemService = taxItemService;
	}

	@GetMapping
	public String viewDeclaration(
			@RequestParam(name = "year", required = false) @Nullable Integer yearParam,
			Model model) {
		List<Integer> years = new ArrayList<>(taxItemService.listAvailableYears());
		int activeYear = yearParam != null ? yearParam : LocalDate.now(TimeZoneConfig.getZoneId()).getYear();
		if (!years.contains(activeYear)) {
			years.add(activeYear);
			years.sort(Comparator.reverseOrder());
		}

		AnnualTaxResult result = declarationService.calculateForYear(activeYear);

		model.addAttribute("years", years);
		model.addAttribute("activeYear", activeYear);
		model.addAttribute("result", result);
		model.addAttribute("declaration", result.declaration());
		model.addAttribute("filingStatuses", TaxFilingStatus.values());
		return "tax-declaration";
	}

	@PostMapping
	public String saveDeclaration(
			@ModelAttribute TaxDeclaration declaration,
			RedirectAttributes redirectAttributes) {
		TaxDeclaration saved = declarationService.saveDeclaration(declaration);
		redirectAttributes.addFlashAttribute("successMessage",
				"Saved tax declaration settings for " + saved.getTaxYear() + ".");
		return "redirect:/tax-declaration?year=" + saved.getTaxYear();
	}

	@PostMapping("/import-payroll")
	public String importPayroll(
			@RequestParam int taxYear,
			RedirectAttributes redirectAttributes) {
		declarationService.importFromPayroll(taxYear);
		redirectAttributes.addFlashAttribute("successMessage",
				"Imported annual payroll totals (gross salary, withheld taxes, and RV/KV/PV/AV) for " + taxYear + ".");
		return "redirect:/tax-declaration?year=" + taxYear;
	}
}
