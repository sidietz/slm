package de.oberamsystems.slm.controller;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.model.Course;
import de.oberamsystems.slm.model.CourseRepository;
import de.oberamsystems.slm.model.LearningPlan;
import de.oberamsystems.slm.model.LearningPlanTopic;
import de.oberamsystems.slm.model.LearningTopicStatus;
import de.oberamsystems.slm.model.LectureNote;
import de.oberamsystems.slm.model.LectureNoteRepository;
import de.oberamsystems.slm.model.StatusEnum;
import de.oberamsystems.slm.service.LearningPlanGeneratorService;
import de.oberamsystems.slm.service.LearningPlanGeneratorService.GenerationResult;
import de.oberamsystems.slm.service.LearningPlanService;
import de.oberamsystems.slm.util.CourseComparator;

@Controller
public class LearningPlanController {

	private final LearningPlanService learningPlanService;
	private final LearningPlanGeneratorService generatorService;
	private final CourseRepository courseRepo;
	private final LectureNoteRepository lectureNoteRepo;

	public LearningPlanController(
			LearningPlanService learningPlanService,
			LearningPlanGeneratorService generatorService,
			CourseRepository courseRepo,
			LectureNoteRepository lectureNoteRepo) {
		this.learningPlanService = learningPlanService;
		this.generatorService = generatorService;
		this.courseRepo = courseRepo;
		this.lectureNoteRepo = lectureNoteRepo;
	}

	@GetMapping("/learning-plans")
	public String listPlans(
			@RequestParam(required = false) @Nullable Long courseId,
			@RequestParam(defaultValue = "ALL") String status,
			@RequestParam(required = false) @Nullable String q,
			Model model) {
		List<LearningPlan> plans = learningPlanService.listPlans(courseId, status, q);
		List<Course> courses = new ArrayList<>(courseRepo.findAll());
		courses.sort(CourseComparator.INSTANCE);

		int totalTopics = 0;
		int masteredTopics = 0;
		int activePlans = 0;
		int remainingMinutes = 0;
		for (LearningPlan p : plans) {
			totalTopics += p.getTotalTopicCount();
			masteredTopics += p.getMasteredTopicCount();
			remainingMinutes += p.getRemainingEstimatedMinutes();
			if (p.getStatus() != StatusEnum.COMPLETED) {
				activePlans++;
			}
		}
		int overallReadiness = totalTopics > 0 ? (int) Math.round((masteredTopics * 100.0) / totalTopics) : 0;

		model.addAttribute("plans", plans);
		model.addAttribute("courses", courses);
		model.addAttribute("selectedCourseId", courseId);
		model.addAttribute("selectedStatus", status);
		model.addAttribute("searchQuery", q != null ? q : "");
		model.addAttribute("activePlanCount", activePlans);
		model.addAttribute("totalTopicCount", totalTopics);
		model.addAttribute("masteredTopicCount", masteredTopics);
		model.addAttribute("overallReadiness", overallReadiness);
		model.addAttribute("remainingMinutes", remainingMinutes);
		return "learning-plans";
	}

	@PostMapping("/learning-plans")
	public String createPlan(
			@RequestParam String title,
			@RequestParam(required = false) @Nullable Long courseId,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate targetDate,
			@RequestParam(required = false) @Nullable String description,
			@RequestParam(defaultValue = "IN_PROGRESS") StatusEnum status,
			RedirectAttributes redirectAttributes) {
		try {
			LearningPlan created = learningPlanService.createPlan(title, courseId, targetDate, description, status);
			redirectAttributes.addFlashAttribute("successMessage",
					"Created learning plan '" + created.getTitle() + "'.");
			return "redirect:/learning-plans/" + Objects.requireNonNull(created.getId());
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to create learning plan: " + ex.getMessage());
			return "redirect:/learning-plans";
		}
	}

	@PostMapping("/learning-plans/generate")
	public String generatePlan(
			@RequestParam Long courseId,
			@RequestParam(required = false) @Nullable Integer lectureNumber,
			@RequestParam(required = false) @Nullable UUID lectureNoteId,
			@RequestParam(required = false) @Nullable String title,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate targetDate,
			@RequestParam(required = false) @Nullable UUID existingPlanId,
			@RequestParam(defaultValue = "true") boolean useAi,
			RedirectAttributes redirectAttributes) {
		try {
			GenerationResult res = generatorService.generateFromLectureNotes(
					courseId, lectureNumber, lectureNoteId, title, targetDate, existingPlanId, useAi);
			String modeLabel = res.mode() == LearningPlanGeneratorService.GenerationMode.AI
					? "AI synthesis"
					: "structured note extraction";
			String msg = String.format("Generated %d topic(s) from %d lecture note(s) via %s.",
					res.generatedTopics().size(), res.sourceNotesCount(), modeLabel);
			if (useAi && res.mode() == LearningPlanGeneratorService.GenerationMode.STRUCTURED_FALLBACK
					&& res.fallbackReason() != null && !res.fallbackReason().isBlank()) {
				msg += " Note: " + res.fallbackReason();
			}
			redirectAttributes.addFlashAttribute("successMessage", msg);
			return "redirect:/learning-plans/" + Objects.requireNonNull(res.plan().getId());
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Could not generate learning plan: " + ex.getMessage());
			return existingPlanId != null ? ("redirect:/learning-plans/" + existingPlanId) : ("redirect:/courses/" + courseId);
		}
	}

	@GetMapping("/learning-plans/{id}")
	public String viewPlan(@PathVariable UUID id, Model model) {
		LearningPlan plan = learningPlanService.getPlanOrThrow(id);
		List<LearningPlanTopic> topics = learningPlanService.getTopics(id);

		List<Course> courses = new ArrayList<>(courseRepo.findAll());
		courses.sort(CourseComparator.INSTANCE);

		List<LectureNote> courseNotes = (plan.getCourse() != null && plan.getCourse().getId() != null)
				? lectureNoteRepo.findByCourseIdOrderByLectureNumberAsc(plan.getCourse().getId())
				: List.of();

		Map<LearningTopicStatus, Integer> statusCounts = new EnumMap<>(LearningTopicStatus.class);
		for (LearningTopicStatus s : LearningTopicStatus.values()) {
			statusCounts.put(s, 0);
		}
		int masteredCount = 0;
		int remainingMinutes = 0;
		for (LearningPlanTopic t : topics) {
			statusCounts.put(t.getStatus(), statusCounts.getOrDefault(t.getStatus(), 0) + 1);
			if (t.getStatus() == LearningTopicStatus.MASTERED) {
				masteredCount++;
			} else if (t.getEstimatedMinutes() != null) {
				remainingMinutes += t.getEstimatedMinutes();
			}
		}
		int totalCount = topics.size();
		int progressPercent = totalCount > 0
				? (int) Math.round((masteredCount * 100.0) / totalCount)
				: (plan.getStatus() == StatusEnum.COMPLETED ? 100 : 0);

		model.addAttribute("plan", plan);
		model.addAttribute("topics", topics);
		model.addAttribute("totalTopics", totalCount);
		model.addAttribute("masteredTopics", masteredCount);
		model.addAttribute("progressPercent", progressPercent);
		model.addAttribute("remainingMinutes", remainingMinutes);
		model.addAttribute("courses", courses);
		model.addAttribute("courseNotes", courseNotes);
		model.addAttribute("topicStatuses", LearningTopicStatus.values());
		model.addAttribute("statusCounts", statusCounts);
		return "learning-plan-detail";
	}

	@PostMapping("/learning-plans/{id}/edit")
	public String updatePlan(
			@PathVariable UUID id,
			@RequestParam String title,
			@RequestParam(required = false) @Nullable Long courseId,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate targetDate,
			@RequestParam(required = false) @Nullable String description,
			@RequestParam(defaultValue = "IN_PROGRESS") StatusEnum status,
			RedirectAttributes redirectAttributes) {
		try {
			learningPlanService.updatePlan(id, title, courseId, targetDate, description, status);
			redirectAttributes.addFlashAttribute("successMessage", "Updated learning plan.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to update learning plan: " + ex.getMessage());
		}
		return "redirect:/learning-plans/" + id;
	}

	@PostMapping("/learning-plans/{id}/delete")
	public String deletePlan(@PathVariable UUID id, RedirectAttributes redirectAttributes) {
		try {
			learningPlanService.deletePlan(id);
			redirectAttributes.addFlashAttribute("successMessage", "Deleted learning plan.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to delete learning plan: " + ex.getMessage());
		}
		return "redirect:/learning-plans";
	}

	@PostMapping("/learning-plans/{id}/topics")
	public String addTopic(
			@PathVariable UUID id,
			@RequestParam String title,
			@RequestParam(required = false) @Nullable String details,
			@RequestParam(defaultValue = "3") int priority,
			@RequestParam(required = false) @Nullable Integer estimatedMinutes,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate targetDate,
			@RequestParam(required = false) @Nullable UUID lectureNoteId,
			RedirectAttributes redirectAttributes) {
		try {
			LearningPlanTopic topic = learningPlanService.addTopic(
					id, title, details, priority, estimatedMinutes, targetDate, lectureNoteId);
			redirectAttributes.addFlashAttribute("successMessage", "Added topic '" + topic.getTitle() + "'.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to add topic: " + ex.getMessage());
		}
		return "redirect:/learning-plans/" + id;
	}

	@PostMapping("/learning-plans/{id}/topics/{topicId}/update")
	public String updateTopic(
			@PathVariable UUID id,
			@PathVariable UUID topicId,
			@RequestParam String title,
			@RequestParam(required = false) @Nullable String details,
			@RequestParam(defaultValue = "3") int priority,
			@RequestParam(required = false) @Nullable LearningTopicStatus status,
			@RequestParam(required = false) @Nullable Integer estimatedMinutes,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate targetDate,
			@RequestParam(required = false) @Nullable UUID lectureNoteId,
			RedirectAttributes redirectAttributes) {
		try {
			learningPlanService.updateTopic(
					id, topicId, title, details, priority, status, estimatedMinutes, targetDate, lectureNoteId);
			redirectAttributes.addFlashAttribute("successMessage", "Updated topic.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to update topic: " + ex.getMessage());
		}
		return "redirect:/learning-plans/" + id;
	}

	@PostMapping("/learning-plans/{id}/topics/{topicId}/status")
	public String changeTopicStatus(
			@PathVariable UUID id,
			@PathVariable UUID topicId,
			@RequestParam(required = false) @Nullable LearningTopicStatus status,
			RedirectAttributes redirectAttributes) {
		try {
			learningPlanService.setTopicStatus(id, topicId, status);
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to update topic status: " + ex.getMessage());
		}
		return "redirect:/learning-plans/" + id;
	}

	@PostMapping("/learning-plans/{id}/topics/{topicId}/move")
	public String moveTopic(
			@PathVariable UUID id,
			@PathVariable UUID topicId,
			@RequestParam String direction,
			RedirectAttributes redirectAttributes) {
		try {
			learningPlanService.reorderTopic(id, topicId, direction);
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to reorder topic: " + ex.getMessage());
		}
		return "redirect:/learning-plans/" + id;
	}

	@PostMapping("/learning-plans/{id}/topics/{topicId}/delete")
	public String deleteTopic(
			@PathVariable UUID id,
			@PathVariable UUID topicId,
			RedirectAttributes redirectAttributes) {
		try {
			learningPlanService.deleteTopic(id, topicId);
			redirectAttributes.addFlashAttribute("successMessage", "Removed topic from learning plan.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to delete topic: " + ex.getMessage());
		}
		return "redirect:/learning-plans/" + id;
	}
}
