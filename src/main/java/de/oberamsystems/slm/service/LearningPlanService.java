package de.oberamsystems.slm.service;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.Course;
import de.oberamsystems.slm.model.CourseRepository;
import de.oberamsystems.slm.model.LearningPlan;
import de.oberamsystems.slm.model.LearningPlanRepository;
import de.oberamsystems.slm.model.LearningPlanTopic;
import de.oberamsystems.slm.model.LearningPlanTopicRepository;
import de.oberamsystems.slm.model.LearningTopicStatus;
import de.oberamsystems.slm.model.LectureNote;
import de.oberamsystems.slm.model.LectureNoteRepository;
import de.oberamsystems.slm.model.StatusEnum;

@Service
public class LearningPlanService {

	private final LearningPlanRepository planRepo;
	private final LearningPlanTopicRepository topicRepo;
	private final CourseRepository courseRepo;
	private final LectureNoteRepository lectureNoteRepo;

	public LearningPlanService(
			LearningPlanRepository planRepo,
			LearningPlanTopicRepository topicRepo,
			CourseRepository courseRepo,
			LectureNoteRepository lectureNoteRepo) {
		this.planRepo = planRepo;
		this.topicRepo = topicRepo;
		this.courseRepo = courseRepo;
		this.lectureNoteRepo = lectureNoteRepo;
	}

	@Transactional(readOnly = true)
	public List<LearningPlan> listPlans(
			@Nullable Long courseId,
			@Nullable String statusFilter,
			@Nullable String search) {
		String statusNorm = (statusFilter != null && !statusFilter.isBlank() && !"ALL".equalsIgnoreCase(statusFilter.trim()))
				? statusFilter.trim().toUpperCase(Locale.ROOT)
				: null;
		String needle = (search != null && !search.isBlank()) ? search.trim().toLowerCase(Locale.ROOT) : null;

		return planRepo.findAllOrderedWithDetails().stream()
				.filter(p -> {
					if (courseId == null) {
						return true;
					}
					if (courseId == -1L) {
						return p.getCourse() == null;
					}
					return p.getCourse() != null && courseId.equals(p.getCourse().getId());
				})
				.filter(p -> statusNorm == null || p.getStatus().name().equals(statusNorm))
				.filter(p -> needle == null
						|| p.getTitle().toLowerCase(Locale.ROOT).contains(needle)
						|| (p.getDescription() != null && p.getDescription().toLowerCase(Locale.ROOT).contains(needle))
						|| (p.getCourse() != null && p.getCourse().getTitle().toLowerCase(Locale.ROOT).contains(needle)))
				.toList();
	}

	@Transactional(readOnly = true)
	public List<LearningPlan> listPlansForCourse(Long courseId) {
		return planRepo.findByCourseIdOrderByLastUpdatedDesc(courseId);
	}

	@Transactional(readOnly = true)
	public LearningPlan getPlanOrThrow(UUID planId) {
		return planRepo.findById(planId)
				.orElseThrow(() -> new IllegalArgumentException("Learning plan not found: " + planId));
	}

	@Transactional(readOnly = true)
	public List<LearningPlanTopic> getTopics(UUID planId) {
		return topicRepo.findByLearningPlanIdOrderBySortOrderAscCreatedAtAsc(planId);
	}

	@Transactional
	public LearningPlan createPlan(
			String title,
			@Nullable Long courseId,
			@Nullable LocalDate targetDate,
			@Nullable String description,
			@Nullable StatusEnum status) {
		String cleanTitle = title != null ? title.trim() : "";
		if (cleanTitle.isEmpty()) {
			throw new IllegalArgumentException("Learning plan title is required.");
		}
		Course course = null;
		if (courseId != null && courseId > 0) {
			course = courseRepo.findById(courseId)
					.orElseThrow(() -> new IllegalArgumentException("Course not found: " + courseId));
		}
		LocalDate effectiveTarget = targetDate;
		if (effectiveTarget == null && course != null && course.getExamDate() != null) {
			effectiveTarget = course.getExamDate().atZoneSameInstant(TimeZoneConfig.getZoneId()).toLocalDate();
		}

		LearningPlan plan = new LearningPlan();
		plan.setTitle(cleanTitle);
		plan.setCourse(course);
		plan.setTargetDate(effectiveTarget);
		plan.setDescription(trimToNull(description));
		plan.setStatus(status != null ? status : StatusEnum.IN_PROGRESS);
		return planRepo.save(plan);
	}

	@Transactional
	public LearningPlan updatePlan(
			UUID planId,
			String title,
			@Nullable Long courseId,
			@Nullable LocalDate targetDate,
			@Nullable String description,
			@Nullable StatusEnum status) {
		LearningPlan plan = getPlanOrThrow(planId);
		String cleanTitle = title != null ? title.trim() : "";
		if (cleanTitle.isEmpty()) {
			throw new IllegalArgumentException("Learning plan title is required.");
		}
		Course course = null;
		if (courseId != null && courseId > 0) {
			course = courseRepo.findById(courseId)
					.orElseThrow(() -> new IllegalArgumentException("Course not found: " + courseId));
		}
		plan.setTitle(cleanTitle);
		plan.setCourse(course);
		plan.setTargetDate(targetDate);
		plan.setDescription(trimToNull(description));
		if (status != null) {
			plan.setStatus(status);
		}
		return planRepo.save(plan);
	}

	@Transactional
	public void deletePlan(UUID planId) {
		LearningPlan plan = getPlanOrThrow(planId);
		List<LearningPlanTopic> topics = topicRepo.findByLearningPlanIdOrderBySortOrderAscCreatedAtAsc(planId);
		if (!topics.isEmpty()) {
			topicRepo.deleteAll(topics);
			topicRepo.flush();
		}
		planRepo.delete(plan);
		planRepo.flush();
	}

	@Transactional
	public LearningPlanTopic addTopic(
			UUID planId,
			String title,
			@Nullable String details,
			int priority,
			@Nullable Integer estimatedMinutes,
			@Nullable LocalDate targetDate,
			@Nullable UUID lectureNoteId) {
		LearningPlan plan = getPlanOrThrow(planId);
		String cleanTitle = title != null ? title.trim() : "";
		if (cleanTitle.isEmpty()) {
			throw new IllegalArgumentException("Topic title is required.");
		}
		LectureNote note = null;
		if (lectureNoteId != null) {
			note = lectureNoteRepo.findById(lectureNoteId)
					.orElseThrow(() -> new IllegalArgumentException("Lecture note not found: " + lectureNoteId));
		}

		List<LearningPlanTopic> existing = topicRepo.findByLearningPlanIdOrderBySortOrderAscCreatedAtAsc(planId);
		int nextOrder = existing.isEmpty() ? 1 : (existing.getLast().getSortOrder() + 1);

		LearningPlanTopic topic = new LearningPlanTopic();
		topic.setLearningPlan(plan);
		topic.setLectureNote(note);
		topic.setTitle(cleanTitle);
		topic.setDetails(trimToNull(details));
		topic.setSortOrder(nextOrder);
		topic.setPriority((short) Math.max(1, Math.min(5, priority)));
		topic.setStatus(LearningTopicStatus.TODO);
		topic.setEstimatedMinutes(estimatedMinutes);
		topic.setTargetDate(targetDate);

		LearningPlanTopic saved = topicRepo.save(topic);
		syncPlanStatusFromTopics(plan);
		return saved;
	}

	@Transactional
	public LearningPlanTopic updateTopic(
			UUID planId,
			UUID topicId,
			String title,
			@Nullable String details,
			int priority,
			@Nullable LearningTopicStatus status,
			@Nullable Integer estimatedMinutes,
			@Nullable LocalDate targetDate,
			@Nullable UUID lectureNoteId) {
		LearningPlanTopic topic = getTopicInPlanOrThrow(planId, topicId);
		String cleanTitle = title != null ? title.trim() : "";
		if (cleanTitle.isEmpty()) {
			throw new IllegalArgumentException("Topic title is required.");
		}
		LectureNote note = null;
		if (lectureNoteId != null) {
			note = lectureNoteRepo.findById(lectureNoteId)
					.orElseThrow(() -> new IllegalArgumentException("Lecture note not found: " + lectureNoteId));
		}

		topic.setTitle(cleanTitle);
		topic.setDetails(trimToNull(details));
		topic.setPriority((short) Math.max(1, Math.min(5, priority)));
		topic.setEstimatedMinutes(estimatedMinutes);
		topic.setTargetDate(targetDate);
		topic.setLectureNote(note);
		if (status != null) {
			applyStatus(topic, status);
		}

		LearningPlanTopic saved = topicRepo.save(topic);
		LearningPlan plan = Objects.requireNonNull(topic.getLearningPlan());
		syncPlanStatusFromTopics(plan);
		return saved;
	}

	@Transactional
	public LearningPlanTopic setTopicStatus(UUID planId, UUID topicId, @Nullable LearningTopicStatus status) {
		LearningPlanTopic topic = getTopicInPlanOrThrow(planId, topicId);
		LearningTopicStatus target = status != null ? status : topic.getStatus().next();
		applyStatus(topic, target);
		LearningPlanTopic saved = topicRepo.save(topic);
		LearningPlan plan = Objects.requireNonNull(topic.getLearningPlan());
		syncPlanStatusFromTopics(plan);
		return saved;
	}

	@Transactional
	public void reorderTopic(UUID planId, UUID topicId, String direction) {
		List<LearningPlanTopic> topics = topicRepo.findByLearningPlanIdOrderBySortOrderAscCreatedAtAsc(planId);
		int idx = -1;
		for (int i = 0; i < topics.size(); i++) {
			if (topicId.equals(topics.get(i).getId())) {
				idx = i;
				break;
			}
		}
		if (idx < 0) {
			throw new IllegalArgumentException("Topic not found in plan: " + topicId);
		}
		int swapIdx = "up".equalsIgnoreCase(direction) ? idx - 1 : idx + 1;
		if (swapIdx < 0 || swapIdx >= topics.size()) {
			return;
		}
		LearningPlanTopic a = topics.get(idx);
		LearningPlanTopic b = topics.get(swapIdx);
		topics.set(idx, b);
		topics.set(swapIdx, a);
		for (int i = 0; i < topics.size(); i++) {
			topics.get(i).setSortOrder(i + 1);
		}
		topicRepo.saveAll(topics);
	}

	@Transactional
	public void deleteTopic(UUID planId, UUID topicId) {
		LearningPlanTopic topic = getTopicInPlanOrThrow(planId, topicId);
		LearningPlan plan = Objects.requireNonNull(topic.getLearningPlan());
		topicRepo.delete(topic);
		topicRepo.flush();
		syncPlanStatusFromTopics(plan);
	}

	private LearningPlanTopic getTopicInPlanOrThrow(UUID planId, UUID topicId) {
		LearningPlanTopic topic = topicRepo.findById(topicId)
				.orElseThrow(() -> new IllegalArgumentException("Learning plan topic not found: " + topicId));
		LearningPlan plan = topic.getLearningPlan();
		if (plan == null || !planId.equals(plan.getId())) {
			throw new IllegalArgumentException("Topic " + topicId + " does not belong to learning plan " + planId);
		}
		return topic;
	}

	private static void applyStatus(LearningPlanTopic topic, LearningTopicStatus target) {
		topic.setStatus(target);
		if (target == LearningTopicStatus.REVIEW || target == LearningTopicStatus.MASTERED) {
			topic.setLastReviewedAt(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
		}
	}

	private void syncPlanStatusFromTopics(LearningPlan plan) {
		UUID planId = plan.getId();
		if (planId == null) {
			return;
		}
		List<LearningPlanTopic> topics = topicRepo.findByLearningPlanIdOrderBySortOrderAscCreatedAtAsc(planId);
		if (topics.isEmpty()) {
			return;
		}
		boolean allMastered = topics.stream().allMatch(t -> t.getStatus() == LearningTopicStatus.MASTERED);
		if (allMastered) {
			plan.setStatus(StatusEnum.COMPLETED);
		} else if (plan.getStatus() == StatusEnum.COMPLETED) {
			plan.setStatus(StatusEnum.IN_PROGRESS);
		}
		planRepo.save(plan);
	}

	private static @Nullable String trimToNull(@Nullable String value) {
		if (value == null) {
			return null;
		}
		String t = value.trim();
		return t.isEmpty() ? null : t;
	}
}
