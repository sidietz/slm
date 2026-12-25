package de.oberamsystems.slm.controller;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import de.oberamsystems.slm.service.LifeInsightsService;
import de.oberamsystems.slm.service.LifeInsightsService.LifeInsightsReport;

@Controller
public class InsightsController {

	private final LifeInsightsService insightsService;

	public InsightsController(LifeInsightsService insightsService) {
		this.insightsService = insightsService;
	}

	@GetMapping("/insights")
	public String viewInsights(
			@RequestParam(name = "range", defaultValue = "30D") @Nullable String range,
			Model model) {
		LifeInsightsReport report = insightsService.buildInsights(range);
		model.addAttribute("report", report);
		return "insights";
	}

	@GetMapping("/insights/api/summary")
	@ResponseBody
	public LifeInsightsReport getInsightsJson(
			@RequestParam(name = "range", defaultValue = "30D") @Nullable String range) {
		return insightsService.buildInsights(range);
	}
}
