package de.oberamsystems.slm.controller;

import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.service.job.JobExecutionService;
import de.oberamsystems.slm.service.job.JobExecutionService.BackgroundQueueSnapshot;

@Controller
@RequestMapping("/jobs")
public class JobController {

	private final JobExecutionService jobExecutionService;

	public JobController(JobExecutionService jobExecutionService) {
		this.jobExecutionService = jobExecutionService;
	}

	@GetMapping
	public String listJobs(
			@RequestParam(required = false) @Nullable String jobType,
			@RequestParam(required = false) @Nullable String queueName,
			Model model) {
		BackgroundQueueSnapshot snapshot = jobExecutionService.getQueueSnapshot(jobType, queueName);
		model.addAttribute("snapshot", snapshot);
		model.addAttribute("selectedJobType", jobType != null ? jobType : "");
		model.addAttribute("selectedQueueName", queueName != null ? queueName : "");
		return "jobs";
	}

	@GetMapping("/api")
	@ResponseBody
	public BackgroundQueueSnapshot apiSnapshot(
			@RequestParam(required = false) @Nullable String jobType,
			@RequestParam(required = false) @Nullable String queueName) {
		return jobExecutionService.getQueueSnapshot(jobType, queueName);
	}

	@PostMapping("/{id}/cancel")
	public String cancelJob(
			@PathVariable UUID id,
			@RequestParam(required = false) @Nullable String returnTo,
			RedirectAttributes redirectAttributes) {
		try {
			jobExecutionService.cancelJob(id);
			redirectAttributes.addFlashAttribute("successMessage", "Queued job cancelled.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		if (returnTo != null && returnTo.startsWith("/")) {
			return "redirect:" + returnTo;
		}
		return "redirect:/jobs";
	}

	@PostMapping("/api/{id}/cancel")
	@ResponseBody
	public ResponseEntity<Map<String, Object>> apiCancelJob(@PathVariable UUID id) {
		try {
			jobExecutionService.cancelJob(id);
			return ResponseEntity.ok(Map.of("status", "CANCELLED", "id", id.toString()));
		} catch (Exception ex) {
			return ResponseEntity.badRequest().body(Map.of("status", "ERROR", "message", ex.getMessage() != null ? ex.getMessage() : "Unable to cancel job."));
		}
	}
}
