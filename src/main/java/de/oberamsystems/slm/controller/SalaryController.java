package de.oberamsystems.slm.controller;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import de.oberamsystems.slm.service.SalaryService;
import de.oberamsystems.slm.service.SalaryService.SalaryReport;
import de.oberamsystems.slm.util.SalaryTimeRange;

@Controller
@RequestMapping("/salary")
public class SalaryController {

	private final SalaryService salaryService;

	public SalaryController(SalaryService salaryService) {
		this.salaryService = salaryService;
	}

	@GetMapping
	public String salary(
			@RequestParam(name = "range", required = false) @Nullable String rangeParam,
			@RequestParam(name = "employerId", required = false) @Nullable Long employerId,
			@RequestParam(name = "includeNonBillable", defaultValue = "false") boolean includeNonBillable,
			Model model) {

		SalaryTimeRange activeRange = SalaryTimeRange.fromParam(rangeParam);
		SalaryReport report = salaryService.calculateSalary(activeRange, employerId, includeNonBillable);

		model.addAttribute("report", report);
		model.addAttribute("timeRanges", SalaryTimeRange.values());
		model.addAttribute("activeRange", activeRange.name());
		model.addAttribute("employers", salaryService.listEmployersSorted());
		model.addAttribute("selectedEmployerId", employerId);
		model.addAttribute("includeNonBillable", includeNonBillable);

		return "salary";
	}
}
