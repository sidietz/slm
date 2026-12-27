package de.oberamsystems.slm.mcp;

import de.oberamsystems.slm.model.*;
import de.oberamsystems.slm.service.LearningPlanGeneratorService;
import de.oberamsystems.slm.service.LearningPlanGeneratorService.GenerationResult;
import de.oberamsystems.slm.service.LearningPlanJobService;
import de.oberamsystems.slm.service.LearningPlanJobService.EnqueueResult;
import de.oberamsystems.slm.service.LearningPlanJobService.JobView;
import de.oberamsystems.slm.service.LearningPlanJobService.QueueSnapshot;
import de.oberamsystems.slm.service.LearningPlanService;
import de.oberamsystems.slm.util.CourseComparator;
import de.oberamsystems.slm.util.DurationFormatter;
import de.oberamsystems.slm.util.SemesterComparator;
import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.converter.StringToOffsetDateTimeConverter;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class McpAcademicTools {

	@Autowired
	private CourseRepository courseRepo;

	@Autowired
	private LectureSessionRepository lectureSessionRepo;

	@Autowired
	private LectureNoteRepository lectureNoteRepo;

	@Autowired
	private HumanRepository humanRepo;

	@Autowired
	private LearningPlanService learningPlanService;

	@Autowired
	private LearningPlanGeneratorService learningPlanGeneratorService;

	@Autowired
	private LearningPlanJobService learningPlanJobService;

	@Tool(description = "Retrieve all distinct academic semesters, sorted chronologically descending (most recent semester first)")
	public List<String> getSemesters() {
		List<String> semesters = new ArrayList<>(courseRepo.findDistinctSemesters());
		semesters.sort(SemesterComparator.DESCENDING);
		return semesters;
	}

	@Tool(description = "Retrieve list of university courses, optionally filtered by semester (e.g. 'WS 2026/27')")
	public List<Map<String, Object>> getCourses(
			@ToolParam(description = "Semester filter (e.g. 'WS 2026/27', 'SS 2027', or null for all)", required = false) String semester) {

		List<Course> list = (semester != null && !semester.isBlank() && !"ALL".equalsIgnoreCase(semester))
				? new ArrayList<>(courseRepo.findAllBySemesterOrderByTitleAsc(semester))
				: new ArrayList<>(courseRepo.findAll());
		list.sort(CourseComparator.INSTANCE);

		return list.stream().map(c -> {
			Map<String, Object> m = new HashMap<>();
			m.put("id", c.getId());
			m.put("title", c.getTitle());
			m.put("code", c.getCode());
			m.put("semester", c.getSemester());
			m.put("ectsCredits", c.getEctsCredits());
			m.put("lecturer", c.getLecturer() != null ? c.getLecturer().getName() : null);
			m.put("defaultRoom", c.getDefaultRoom());
			m.put("examDate", c.getExamDate() != null ? c.getExamDate().toString() : null);
			m.put("examLocation", c.getExamLocation());
			m.put("grade", c.getGrade());
			m.put("status", c.getStatus() != null ? c.getStatus().name() : null);
			return m;
		}).collect(Collectors.toList());
	}

	@Tool(description = "Get detailed information for a university course including syllabus, notes, and attended lectures")
	public Map<String, Object> getCourseDetails(
			@ToolParam(description = "Course ID", required = true) Long courseId) {

		Course course = courseRepo.findById(courseId).orElse(null);
		if (course == null) {
			Map<String, Object> err = new HashMap<>();
			err.put("error", "Course not found for ID: " + courseId);
			return err;
		}

		List<LectureNote> notes = lectureNoteRepo.findByCourseIdOrderByLectureNumberAsc(courseId);
		List<LectureSession> sessions = lectureSessionRepo.findByCourseIdOrderByLectureNumberAsc(courseId);

		Map<String, Object> res = new HashMap<>();
		res.put("id", course.getId());
		res.put("title", course.getTitle());
		res.put("code", course.getCode());
		res.put("semester", course.getSemester());
		res.put("ectsCredits", course.getEctsCredits());
		res.put("lecturer", course.getLecturer() != null ? course.getLecturer().getName() : null);
		res.put("syllabus", course.getSyllabus());
		res.put("defaultRoom", course.getDefaultRoom());
		res.put("examDate", course.getExamDate() != null ? course.getExamDate().toString() : null);
		res.put("examLocation", course.getExamLocation());
		res.put("notesCount", notes.size());
		res.put("sessionsCount", sessions.size());

		List<Map<String, Object>> notesSummary = notes.stream().map(n -> {
			Map<String, Object> nm = new HashMap<>();
			nm.put("id", String.valueOf(n.getId()));
			nm.put("lectureNumber", n.getLectureNumber());
			nm.put("title", n.getTitle());
			nm.put("lectureDate", n.getLectureDate() != null ? n.getLectureDate().toString() : null);
			nm.put("keyConcepts", n.getKeyConcepts());
			nm.put("examRelevance", n.getExamRelevanceRating());
			nm.put("hasHomework", n.getHasHomework());
			return nm;
		}).collect(Collectors.toList());
		res.put("notes", notesSummary);

		return res;
	}

	@Tool(description = "Log attendance at a university lecture session contributing to Net Focused Time")
	public Map<String, Object> logLectureSession(
			@ToolParam(description = "Course ID", required = true) Long courseId,
			@ToolParam(description = "Academic activity type: LECTURE, PREPARATION, LEARNING, HOMEWORK, LAB, PROJECT, PRESENTATION (default: LECTURE)", required = false) String activityType,
			@ToolParam(description = "Lecture sequential number (e.g. 1, 2, 3)", required = false) Integer lectureNumber,
			@ToolParam(description = "Lecture / activity topic title (e.g. 'Indexing and B-Trees', 'Lab 2')", required = true) String topic,
			@ToolParam(description = "Room or online meeting URL", required = false) String room,
			@ToolParam(description = "Start timestamp in ISO-8601 (e.g. '2026-10-19T10:15:00')", required = true) String startTime,
			@ToolParam(description = "End timestamp in ISO-8601 (e.g. '2026-10-19T11:45:00')", required = true) String endTime,
			@ToolParam(description = "Break or pause duration in minutes (default 0)", required = false) Integer breakMinutes,
			@ToolParam(description = "Attention / focus rating from 1 to 5 (default 4)", required = false) Integer focusRating,
			@ToolParam(description = "Comment or summary notes taken during the lecture", required = false) String comment) {

		Course course = courseRepo.findById(courseId).orElse(null);
		if (course == null) {
			Map<String, Object> err = new HashMap<>();
			err.put("error", "Course not found for ID: " + courseId);
			return err;
		}

		LectureSession ls = new LectureSession();
		ls.setCourse(course);
		if (activityType != null && !activityType.isBlank()) {
			try {
				ls.setActivityType(LectureActivityType.valueOf(activityType.toUpperCase(Locale.ROOT).trim()));
			} catch (IllegalArgumentException e) {
				ls.setActivityType(LectureActivityType.LECTURE);
			}
		} else {
			ls.setActivityType(LectureActivityType.LECTURE);
		}
		ls.setLectureNumber(lectureNumber != null ? lectureNumber : 1);
		ls.setTopic(topic);
		ls.setRoom(room != null && !room.isBlank() ? room : course.getDefaultRoom());
		OffsetDateTime sTime = StringToOffsetDateTimeConverter.parse(startTime);
		if (sTime == null) {
			throw new IllegalArgumentException("Invalid startTime: " + startTime);
		}
		ls.setStart(sTime);
		ls.setEnd(StringToOffsetDateTimeConverter.parse(endTime));
		ls.setBreakDuration(DurationFormatter.fromMinutes(breakMinutes != null ? breakMinutes.longValue() : 0L));
		ls.setFocusRating((focusRating != null && focusRating >= 1 && focusRating <= 5) ? focusRating : 4);
		ls.setComment(comment);

		lectureSessionRepo.save(ls);

		Map<String, Object> res = new HashMap<>();
		res.put("id", ls.getId());
		res.put("course", course.getTitle());
		res.put("activityType", ls.getActivityType().name());
		res.put("topic", ls.getTopic());
		res.put("start", ls.getStart().toString());
		res.put("end", ls.getEnd() != null ? ls.getEnd().toString() : "");
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Save or update lecture notes in rich Markdown format with key concepts summary and exam relevance rating")
	public Map<String, Object> saveLectureNote(
			@ToolParam(description = "Course ID", required = true) Long courseId,
			@ToolParam(description = "Note title / lecture topic", required = true) String title,
			@ToolParam(description = "Full lecture notes in Markdown format", required = true) String markdownContent,
			@ToolParam(description = "Lecture sequential number (e.g. 1, 2, 3)", required = false) Integer lectureNumber,
			@ToolParam(description = "Date of the lecture (ISO date YYYY-MM-DD, defaults to today)", required = false) String lectureDate,
			@ToolParam(description = "Key concepts or keywords (comma-separated tags)", required = false) String keyConcepts,
			@ToolParam(description = "2-3 sentence executive takeaway summary", required = false) String summary,
			@ToolParam(description = "Whether homework was assigned (default false)", required = false) Boolean hasHomework,
			@ToolParam(description = "Action items or homework exercises to complete", required = false) String homeworkTodo,
			@ToolParam(description = "Exam relevance rating from 1 (minor) to 5 (critical)", required = false) Integer examRating) {

		Course course = courseRepo.findById(courseId).orElse(null);
		if (course == null) {
			Map<String, Object> err = new HashMap<>();
			err.put("error", "Course not found for ID: " + courseId);
			return err;
		}

		LectureNote note = new LectureNote();
		note.setCourse(course);
		note.setTitle(title);
		note.setContentMarkdown(markdownContent);
		note.setLectureNumber(lectureNumber != null ? lectureNumber : 1);
		note.setLectureDate(lectureDate != null ? LocalDate.parse(lectureDate) : LocalDate.now(TimeZoneConfig.getZoneId()));
		note.setKeyConcepts(keyConcepts);
		note.setSummary(summary);
		note.setHasHomework(hasHomework != null ? hasHomework : false);
		note.setHomeworkTodo(homeworkTodo);
		note.setExamRelevanceRating(examRating != null ? examRating : 3);

		LectureNote saved = lectureNoteRepo.save(note);

		Map<String, Object> res = new HashMap<>();
		res.put("id", String.valueOf(saved.getId()));
		res.put("course", course.getTitle());
		res.put("title", saved.getTitle());
		res.put("lectureNumber", saved.getLectureNumber());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Search across all lecture notes by keyword in title, markdown content, or key concepts tags")
	public List<Map<String, Object>> searchLectureNotes(
			@ToolParam(description = "Search keyword or topic query", required = true) String query) {

		List<LectureNote> notes = lectureNoteRepo.searchNotes(query);
		return notes.stream().map(n -> {
			Map<String, Object> m = new HashMap<>();
			m.put("id", String.valueOf(n.getId()));
			m.put("course", n.getCourse() != null ? n.getCourse().getTitle() : null);
			m.put("title", n.getTitle());
			m.put("lectureNumber", n.getLectureNumber());
			m.put("lectureDate", n.getLectureDate() != null ? n.getLectureDate().toString() : null);
			m.put("summary", n.getSummary());
			m.put("keyConcepts", n.getKeyConcepts());
			m.put("examRelevance", n.getExamRelevanceRating());
			return m;
		}).collect(Collectors.toList());
	}

	@Tool(description = "Create a new university course for an academic semester")
	public Map<String, Object> createCourse(
			@ToolParam(description = "Course title (e.g. 'Distributed Systems')") String title,
			@ToolParam(description = "Course code (e.g. 'IN2259')") String code,
			@ToolParam(description = "Academic semester (e.g. 'WS 2026/27', 'SS 2026')") String semester,
			@ToolParam(description = "Optional ECTS credits (e.g. 5.0)", required = false) @Nullable BigDecimal ectsCredits,
			@ToolParam(description = "Optional lecturer Human ID (use listHumans to look up)", required = false) @Nullable Long lecturerId,
			@ToolParam(description = "Optional default lecture hall or room", required = false) @Nullable String defaultRoom,
			@ToolParam(description = "Optional syllabus or course overview", required = false) @Nullable String syllabus) {

		Human lecturer = null;
		if (lecturerId != null) {
			lecturer = humanRepo.findById(lecturerId)
					.orElseThrow(() -> new IllegalArgumentException("Lecturer (Human) not found with ID: " + lecturerId));
		}

		Course course = new Course(title.trim(), code.trim(), semester.trim(), ectsCredits, lecturer);
		course.setDefaultRoom(defaultRoom);
		course.setSyllabus(syllabus);
		course = courseRepo.save(course);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", course.getId());
		res.put("title", course.getTitle());
		res.put("code", course.getCode());
		res.put("semester", course.getSemester());
		res.put("ectsCredits", course.getEctsCredits());
		res.put("lecturer", lecturer != null ? lecturer.getFullName() : null);
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Retrieve full content (Markdown body, summary, key concepts, homework, exam relevance) of a single recorded lecture note by UUID")
	public Map<String, Object> getLectureNote(
			@ToolParam(description = "UUID of the lecture note (from getCourseDetails or searchLectureNotes)") String noteId) {
		LectureNote note = lectureNoteRepo.findById(UUID.fromString(noteId.trim()))
				.orElseThrow(() -> new IllegalArgumentException("Lecture note not found: " + noteId));
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", String.valueOf(note.getId()));
		res.put("courseId", note.getCourse() != null ? note.getCourse().getId() : null);
		res.put("courseTitle", note.getCourse() != null ? note.getCourse().getTitle() : null);
		res.put("lectureNumber", note.getLectureNumber());
		res.put("lectureDate", note.getLectureDate() != null ? note.getLectureDate().toString() : null);
		res.put("title", note.getTitle());
		res.put("summary", note.getSummary());
		res.put("keyConcepts", note.getKeyConcepts());
		res.put("examRelevance", note.getExamRelevanceRating());
		res.put("hasHomework", note.getHasHomework());
		res.put("homeworkTodo", note.getHomeworkTodo());
		res.put("contentMarkdown", note.getContentMarkdown());
		return res;
	}

	@Tool(description = "Synchronously generate a Learning Plan (Lernplan) of study topics from recorded lecture notes (for long-running AI generation, prefer enqueueLearningPlanGeneration so the request does not block)")
	public Map<String, Object> generateLearningPlanFromLectureNotes(
			@ToolParam(description = "Course ID (use getCourses to look up)") Long courseId,
			@ToolParam(description = "Optional specific lecture number (e.g. 3) to generate a plan only for that lecture; omit to synthesize all recorded notes of the course", required = false) @Nullable Integer lectureNumber,
			@ToolParam(description = "Optional specific lecture note UUID to generate a plan from a single note", required = false) @Nullable String lectureNoteId,
			@ToolParam(description = "Optional custom title for the generated learning plan", required = false) @Nullable String title,
			@ToolParam(description = "Optional target/exam date in YYYY-MM-DD format (defaults to course exam date if set)", required = false) @Nullable String targetDate,
			@ToolParam(description = "Optional existing learning plan UUID to append generated topics into instead of creating a new plan", required = false) @Nullable String existingPlanId,
			@ToolParam(description = "Whether to use AI synthesis when LLM is reachable (default true; falls back to deterministic extraction if unavailable)", required = false) @Nullable Boolean useAi) {

		UUID noteUuid = (lectureNoteId != null && !lectureNoteId.isBlank()) ? UUID.fromString(lectureNoteId.trim()) : null;
		UUID existingUuid = (existingPlanId != null && !existingPlanId.isBlank()) ? UUID.fromString(existingPlanId.trim()) : null;
		LocalDate parsedTarget = (targetDate != null && !targetDate.isBlank()) ? LocalDate.parse(targetDate.trim()) : null;
		boolean aiFlag = useAi == null || useAi;

		GenerationResult result = learningPlanGeneratorService.generateFromLectureNotes(
				courseId, lectureNumber, noteUuid, title, parsedTarget, existingUuid, aiFlag);

		UUID planId = Objects.requireNonNull(result.plan().getId());
		List<LearningPlanTopic> allPlanTopics = learningPlanService.getTopics(planId);
		Map<String, Object> res = toLearningPlanSummaryMap(result.plan(), allPlanTopics);
		res.put("generationMode", result.mode().name());
		res.put("sourceNotesCount", result.sourceNotesCount());
		res.put("generatedTopicCount", result.generatedTopics().size());
		res.put("fallbackReason", result.fallbackReason());
		res.put("generatedTopics", result.generatedTopics().stream().map(McpAcademicTools::toTopicMap).toList());
		res.put("statusResult", "SUCCESS");
		return res;
	}

	@Tool(description = "List all Learning Plans (Lernpläne) with mastery progress and remaining estimated study time, optionally filtered by courseId or status")
	public List<Map<String, Object>> listLearningPlans(
			@ToolParam(description = "Optional Course ID filter (use getCourses to look up, or -1 for standalone plans)", required = false) @Nullable Long courseId,
			@ToolParam(description = "Optional status filter: PLANNED, IN_PROGRESS, COMPLETED, or ALL", required = false) @Nullable String status) {
		return learningPlanService.listPlans(courseId, status, null).stream()
				.map(McpAcademicTools::toLearningPlanSummaryMap)
				.toList();
	}

	@Tool(description = "Get full details and ordered study topics of a single Learning Plan (Lernplan) by UUID")
	public Map<String, Object> getLearningPlan(
			@ToolParam(description = "UUID of the learning plan (from listLearningPlans)") String planId) {
		UUID id = UUID.fromString(planId.trim());
		LearningPlan plan = learningPlanService.getPlanOrThrow(id);
		List<LearningPlanTopic> topics = learningPlanService.getTopics(id);

		Map<String, Object> res = toLearningPlanSummaryMap(plan, topics);
		res.put("topics", topics.stream().map(McpAcademicTools::toTopicMap).toList());
		return res;
	}

	@Tool(description = "Create a new Learning Plan (Lernplan) manually, optionally linked to a university course and pre-populated with initial topic titles")
	public Map<String, Object> createLearningPlan(
			@ToolParam(description = "Learning plan title (e.g. 'Klausurvorbereitung Verteilte Systeme')") String title,
			@ToolParam(description = "Optional Course ID to link to (use getCourses to look up)", required = false) @Nullable Long courseId,
			@ToolParam(description = "Optional target/exam date in YYYY-MM-DD format (defaults to course exam date)", required = false) @Nullable String targetDate,
			@ToolParam(description = "Optional description or study strategy", required = false) @Nullable String description,
			@ToolParam(description = "Optional list of initial subject-matter topic titles to add", required = false) @Nullable List<String> initialTopics) {

		LocalDate parsedTarget = (targetDate != null && !targetDate.isBlank()) ? LocalDate.parse(targetDate.trim()) : null;
		LearningPlan plan = learningPlanService.createPlan(title, courseId, parsedTarget, description, StatusEnum.IN_PROGRESS);
		UUID planId = Objects.requireNonNull(plan.getId());

		List<LearningPlanTopic> addedTopics = new ArrayList<>();
		if (initialTopics != null) {
			for (String topicTitle : initialTopics) {
				if (topicTitle != null && !topicTitle.isBlank()) {
					addedTopics.add(learningPlanService.addTopic(planId, topicTitle, null, 3, null, null, null));
				}
			}
		}

		LearningPlan refreshed = learningPlanService.getPlanOrThrow(planId);
		Map<String, Object> res = toLearningPlanSummaryMap(refreshed, addedTopics);
		res.put("topics", addedTopics.stream().map(McpAcademicTools::toTopicMap).toList());
		res.put("statusResult", "SUCCESS");
		return res;
	}

	@Tool(description = "Add a subject-matter study topic to an existing Learning Plan (Lernplan)")
	public Map<String, Object> addLearningPlanTopic(
			@ToolParam(description = "UUID of the learning plan (from listLearningPlans)") String planId,
			@ToolParam(description = "Topic / subject matter title") String title,
			@ToolParam(description = "Optional Markdown details, sub-concepts, or exercises", required = false) @Nullable String details,
			@ToolParam(description = "Priority 1..5 (5 = highest exam relevance, default 3)", required = false) @Nullable Integer priority,
			@ToolParam(description = "Optional estimated study time in minutes", required = false) @Nullable Integer estimatedMinutes,
			@ToolParam(description = "Optional target study date in YYYY-MM-DD format", required = false) @Nullable String targetDate,
			@ToolParam(description = "Optional source LectureNote UUID", required = false) @Nullable String lectureNoteId) {

		LocalDate parsedTarget = (targetDate != null && !targetDate.isBlank()) ? LocalDate.parse(targetDate.trim()) : null;
		UUID noteUuid = (lectureNoteId != null && !lectureNoteId.isBlank()) ? UUID.fromString(lectureNoteId.trim()) : null;
		int prio = priority != null ? priority : 3;

		LearningPlanTopic saved = learningPlanService.addTopic(
				UUID.fromString(planId.trim()), title, details, prio, estimatedMinutes, parsedTarget, noteUuid);
		Map<String, Object> res = toTopicMap(saved);
		res.put("statusResult", "SUCCESS");
		return res;
	}

	@Tool(description = "Update a Learning Plan topic's study status (TODO, IN_PROGRESS, REVIEW, MASTERED) and optionally its title, details, or priority")
	public Map<String, Object> updateLearningPlanTopicStatus(
			@ToolParam(description = "UUID of the learning plan") String planId,
			@ToolParam(description = "UUID of the topic (from getLearningPlan)") String topicId,
			@ToolParam(description = "New status: TODO, IN_PROGRESS, REVIEW, or MASTERED") String status,
			@ToolParam(description = "Optional updated title", required = false) @Nullable String title,
			@ToolParam(description = "Optional updated Markdown details", required = false) @Nullable String details,
			@ToolParam(description = "Optional updated priority 1..5", required = false) @Nullable Integer priority) {

		UUID pId = UUID.fromString(planId.trim());
		UUID tId = UUID.fromString(topicId.trim());
		LearningTopicStatus parsedStatus = LearningTopicStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));

		LearningPlanTopic updated;
		if (title != null || details != null || priority != null) {
			LearningPlanTopic existing = learningPlanService.getTopics(pId).stream()
					.filter(t -> tId.equals(t.getId()))
					.findFirst()
					.orElseThrow(() -> new IllegalArgumentException("Topic not found in plan: " + topicId));
			updated = learningPlanService.updateTopic(
					pId,
					tId,
					title != null && !title.isBlank() ? title : existing.getTitle(),
					details != null ? details : existing.getDetails(),
					priority != null ? priority : existing.getPriority(),
					parsedStatus,
					existing.getEstimatedMinutes(),
					existing.getTargetDate(),
					existing.getLectureNote() != null ? existing.getLectureNote().getId() : null);
		} else {
			updated = learningPlanService.setTopicStatus(pId, tId, parsedStatus);
		}

		Map<String, Object> res = toTopicMap(updated);
		res.put("statusResult", "SUCCESS");
		return res;
	}

	@Tool(description = "Delete a Learning Plan (Lernplan) and all its topics by UUID")
	public Map<String, Object> deleteLearningPlan(
			@ToolParam(description = "UUID of the learning plan to delete") String planId) {
		UUID id = UUID.fromString(planId.trim());
		learningPlanService.deletePlan(id);
		return Map.of("planId", id.toString(), "status", "DELETED");
	}

	@Tool(description = "Dispatch an asynchronous background job to generate a Learning Plan (Lernplan) from recorded lecture notes (default: 1 active LLM job at a time with a FIFO queue). Returns immediately with jobId, status, and queuePosition.")
	public Map<String, Object> enqueueLearningPlanGeneration(
			@ToolParam(description = "Course ID (use getCourses to look up)") Long courseId,
			@ToolParam(description = "Optional specific lecture number (e.g. 3); omit to synthesize all recorded notes of the course", required = false) @Nullable Integer lectureNumber,
			@ToolParam(description = "Optional specific lecture note UUID", required = false) @Nullable String lectureNoteId,
			@ToolParam(description = "Optional custom title for the generated learning plan", required = false) @Nullable String title,
			@ToolParam(description = "Optional target/exam date in YYYY-MM-DD format", required = false) @Nullable String targetDate,
			@ToolParam(description = "Optional existing learning plan UUID to append topics into", required = false) @Nullable String existingPlanId,
			@ToolParam(description = "Whether to use AI synthesis (default true)", required = false) @Nullable Boolean useAi) {

		UUID noteUuid = (lectureNoteId != null && !lectureNoteId.isBlank()) ? UUID.fromString(lectureNoteId.trim()) : null;
		UUID existingUuid = (existingPlanId != null && !existingPlanId.isBlank()) ? UUID.fromString(existingPlanId.trim()) : null;
		LocalDate parsedTarget = (targetDate != null && !targetDate.isBlank()) ? LocalDate.parse(targetDate.trim()) : null;
		boolean aiFlag = useAi == null || useAi;

		EnqueueResult res = learningPlanJobService.enqueueJob(
				courseId, lectureNumber, noteUuid, title, parsedTarget, existingUuid, aiFlag);

		Map<String, Object> out = new LinkedHashMap<>();
		out.put("jobId", String.valueOf(res.job().getId()));
		out.put("courseId", courseId);
		out.put("courseTitle", res.job().getCourse() != null ? res.job().getCourse().getTitle() : null);
		out.put("status", res.job().getStatus().name());
		out.put("queuePosition", res.queuePosition());
		out.put("alreadyActive", res.alreadyActive());
		out.put("maxConcurrency", learningPlanJobService.getMaxConcurrency());
		out.put("statusResult", "QUEUED");
		return out;
	}

	@Tool(description = "List active (QUEUED/RUNNING) and recent Learning Plan generation jobs along with queue counts and maxConcurrency")
	public Map<String, Object> listLearningPlanJobs(
			@ToolParam(description = "Optional Course ID filter", required = false) @Nullable Long courseId) {
		QueueSnapshot snap = learningPlanJobService.getQueueSnapshot(courseId);
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("activeCount", snap.activeCount());
		out.put("runningCount", snap.runningCount());
		out.put("queuedCount", snap.queuedCount());
		out.put("maxConcurrency", snap.maxConcurrency());
		out.put("jobs", snap.jobs().stream().map(McpAcademicTools::toJobMap).toList());
		return out;
	}

	@Tool(description = "Check status, queue position, elapsed time, and resulting planId of a Learning Plan generation job by UUID")
	public Map<String, Object> getLearningPlanJob(
			@ToolParam(description = "UUID of the generation job (from enqueueLearningPlanGeneration or listLearningPlanJobs)") String jobId) {
		JobView view = learningPlanJobService.getJobView(UUID.fromString(jobId.trim()));
		return toJobMap(view);
	}

	@Tool(description = "Cancel a QUEUED Learning Plan generation job before the worker starts processing it")
	public Map<String, Object> cancelLearningPlanJob(
			@ToolParam(description = "UUID of the queued generation job to cancel") String jobId) {
		UUID id = UUID.fromString(jobId.trim());
		LearningPlanGenerationJob cancelled = learningPlanJobService.cancelJob(id);
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("jobId", String.valueOf(cancelled.getId()));
		out.put("status", cancelled.getStatus().name());
		out.put("message", cancelled.getMessage());
		return out;
	}

	private static Map<String, Object> toJobMap(JobView j) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("jobId", j.id().toString());
		m.put("courseId", j.courseId());
		m.put("courseTitle", j.courseTitle());
		m.put("lectureNumber", j.lectureNumber());
		m.put("status", j.status().name());
		m.put("queuePosition", j.queuePosition());
		m.put("elapsedSeconds", j.elapsedSeconds());
		m.put("resultPlanId", j.resultPlanId() != null ? j.resultPlanId().toString() : null);
		m.put("resultPlanTitle", j.resultPlanTitle());
		m.put("generationMode", j.generationMode());
		m.put("sourceNotesCount", j.sourceNotesCount());
		m.put("generatedTopicCount", j.generatedTopicCount());
		m.put("message", j.message());
		return m;
	}

	private static Map<String, Object> toLearningPlanSummaryMap(LearningPlan p) {
		return toLearningPlanSummaryMap(p, p.getTopics());
	}

	private static Map<String, Object> toLearningPlanSummaryMap(LearningPlan p, List<LearningPlanTopic> topics) {
		int total = topics.size();
		int mastered = 0;
		int remainingMinutes = 0;
		for (LearningPlanTopic t : topics) {
			if (t.getStatus() == LearningTopicStatus.MASTERED) {
				mastered++;
			} else if (t.getEstimatedMinutes() != null) {
				remainingMinutes += t.getEstimatedMinutes();
			}
		}
		int progressPercent = total > 0
				? (int) Math.round((mastered * 100.0) / total)
				: (p.getStatus() == StatusEnum.COMPLETED ? 100 : 0);

		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", String.valueOf(p.getId()));
		m.put("title", p.getTitle());
		m.put("courseId", p.getCourse() != null ? p.getCourse().getId() : null);
		m.put("courseTitle", p.getCourse() != null ? p.getCourse().getTitle() : null);
		m.put("description", p.getDescription());
		m.put("targetDate", p.getTargetDate() != null ? p.getTargetDate().toString() : null);
		m.put("status", p.getStatus().name());
		m.put("totalTopics", total);
		m.put("masteredTopics", mastered);
		m.put("progressPercent", progressPercent);
		m.put("remainingEstimatedMinutes", remainingMinutes);
		return m;
	}

	private static Map<String, Object> toTopicMap(LearningPlanTopic t) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", String.valueOf(t.getId()));
		m.put("sortOrder", t.getSortOrder());
		m.put("title", t.getTitle());
		m.put("details", t.getDetails());
		m.put("priority", t.getPriority());
		m.put("status", t.getStatus().name());
		m.put("estimatedMinutes", t.getEstimatedMinutes());
		m.put("targetDate", t.getTargetDate() != null ? t.getTargetDate().toString() : null);
		m.put("lectureNoteId", t.getLectureNote() != null ? String.valueOf(t.getLectureNote().getId()) : null);
		m.put("lectureNoteTitle", t.getLectureNote() != null ? t.getLectureNote().getTitle() : null);
		return m;
	}
}
