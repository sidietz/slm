package de.oberamsystems.slm.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class LearningPlanGeneratorService {

	private static final Logger log = LoggerFactory.getLogger(LearningPlanGeneratorService.class);
	private static final int MAX_PROMPT_CHARS = 24_000;
	private static final Pattern MARKDOWN_HEADING = Pattern.compile("^\\s{0,3}(#{2,3})\\s+(.+?)\\s*#*\\s*$");

	public enum GenerationMode {
		AI,
		STRUCTURED_FALLBACK
	}

	public record DraftTopic(
			String title,
			@Nullable String details,
			int priority,
			int estimatedMinutes,
			@Nullable Integer lectureNumber,
			@Nullable UUID lectureNoteId) {
	}

	public record GenerationResult(
			LearningPlan plan,
			List<LearningPlanTopic> generatedTopics,
			GenerationMode mode,
			int sourceNotesCount,
			@Nullable String fallbackReason) {
	}

	private final CourseRepository courseRepo;
	private final LectureNoteRepository lectureNoteRepo;
	private final LearningPlanRepository planRepo;
	private final LearningPlanTopicRepository topicRepo;
	private final ObjectMapper objectMapper;

	@Autowired(required = false)
	private @Nullable ObjectProvider<ChatModel> chatModelProvider;

	@Autowired(required = false)
	private @Nullable PlatformTransactionManager transactionManager;

	private @Nullable ChatModel chatModelOverride;

	public LearningPlanGeneratorService(
			CourseRepository courseRepo,
			LectureNoteRepository lectureNoteRepo,
			LearningPlanRepository planRepo,
			LearningPlanTopicRepository topicRepo,
			ObjectMapper objectMapper) {
		this.courseRepo = courseRepo;
		this.lectureNoteRepo = lectureNoteRepo;
		this.planRepo = planRepo;
		this.topicRepo = topicRepo;
		this.objectMapper = objectMapper;
	}

	void setChatModelForTest(@Nullable ChatModel chatModel) {
		this.chatModelOverride = chatModel;
	}

	private @Nullable ChatModel resolveChatModel() {
		if (chatModelOverride != null) {
			return chatModelOverride;
		}
		return chatModelProvider != null ? chatModelProvider.getIfAvailable() : null;
	}

	public GenerationResult generateFromLectureNotes(
			Long courseId,
			@Nullable Integer lectureNumber,
			@Nullable UUID lectureNoteId,
			@Nullable String customTitle,
			@Nullable LocalDate customTargetDate,
			@Nullable UUID existingPlanId,
			boolean useAi) {

		Course course = courseRepo.findById(courseId)
				.orElseThrow(() -> new IllegalArgumentException("Course not found: " + courseId));

		List<LectureNote> notes = resolveSourceNotes(courseId, lectureNumber, lectureNoteId);
		if (notes.isEmpty()) {
			throw new IllegalStateException(
					"No recorded lecture notes found for course '" + course.getTitle() + "'"
							+ (lectureNumber != null ? " (Lecture #" + lectureNumber + ")" : "") + ".");
		}

		GenerationMode mode = GenerationMode.STRUCTURED_FALLBACK;
		String fallbackReason = null;
		List<DraftTopic> drafts = List.of();
		ChatModel activeModel = resolveChatModel();

		// Execute potentially long-running LLM HTTP call outside an open DB transaction
		if (useAi && activeModel != null) {
			long startNanos = System.nanoTime();
			try {
				List<DraftTopic> aiDrafts = generateWithAi(activeModel, course, notes);
				if (!aiDrafts.isEmpty()) {
					drafts = aiDrafts;
					mode = GenerationMode.AI;
					double elapsedSec = (System.nanoTime() - startNanos) / 1_000_000_000.0;
					log.info("Generated {} AI learning plan topic(s) for course '{}' from {} note(s) in {}s",
							aiDrafts.size(), course.getTitle(), notes.size(), String.format(Locale.US, "%.1f", elapsedSec));
				} else {
					fallbackReason = "LLM returned no structured topics; used deterministic note extraction.";
				}
			} catch (Exception ex) {
				String causeSummary = describeException(ex);
				log.warn("AI learning plan generation failed for course '{}'; falling back to structured extraction: {}",
						course.getTitle(), causeSummary, ex);
				fallbackReason = "LLM call failed (" + causeSummary + "); used deterministic note extraction.";
			}
		} else if (!useAi) {
			fallbackReason = "Structured extraction requested (useAi=false).";
		} else {
			fallbackReason = "No ChatModel configured; used deterministic note extraction.";
		}

		if (drafts.isEmpty()) {
			drafts = extractStructuredDrafts(notes);
		}

		final List<DraftTopic> finalDrafts = drafts;
		final GenerationMode finalMode = mode;
		final @Nullable String finalFallbackReason = fallbackReason;

		if (transactionManager != null) {
			TransactionTemplate tx = new TransactionTemplate(transactionManager);
			GenerationResult persisted = tx.execute(status -> persistGeneratedPlan(
					courseId, lectureNumber, lectureNoteId, customTitle, customTargetDate, existingPlanId,
					notes, finalDrafts, finalMode, finalFallbackReason));
			return Objects.requireNonNull(persisted);
		}
		return persistGeneratedPlan(
				courseId, lectureNumber, lectureNoteId, customTitle, customTargetDate, existingPlanId,
				notes, finalDrafts, finalMode, finalFallbackReason);
	}

	private GenerationResult persistGeneratedPlan(
			Long courseId,
			@Nullable Integer lectureNumber,
			@Nullable UUID lectureNoteId,
			@Nullable String customTitle,
			@Nullable LocalDate customTargetDate,
			@Nullable UUID existingPlanId,
			List<LectureNote> notes,
			List<DraftTopic> drafts,
			GenerationMode mode,
			@Nullable String fallbackReason) {

		Course course = courseRepo.findById(courseId)
				.orElseThrow(() -> new IllegalArgumentException("Course not found: " + courseId));

		Map<Integer, LectureNote> noteByLectureNumber = new HashMap<>();
		Map<UUID, LectureNote> noteById = new HashMap<>();
		for (LectureNote n : notes) {
			if (n.getLectureNumber() != null) {
				noteByLectureNumber.putIfAbsent(n.getLectureNumber(), n);
			}
			if (n.getId() != null) {
				noteById.put(n.getId(), n);
			}
		}

		LearningPlan plan;
		int startOrder = 1;
		if (existingPlanId != null) {
			plan = planRepo.findById(existingPlanId)
					.orElseThrow(() -> new IllegalArgumentException("Existing learning plan not found: " + existingPlanId));
			List<LearningPlanTopic> existingTopics = topicRepo.findByLearningPlanIdOrderBySortOrderAscCreatedAtAsc(existingPlanId);
			startOrder = existingTopics.isEmpty() ? 1 : (existingTopics.getLast().getSortOrder() + 1);
			if (plan.getStatus() == StatusEnum.COMPLETED) {
				plan.setStatus(StatusEnum.IN_PROGRESS);
			}
			plan = planRepo.save(plan);
		} else {
			LocalDate effectiveTarget = customTargetDate;
			if (effectiveTarget == null && course.getExamDate() != null) {
				effectiveTarget = course.getExamDate().atZoneSameInstant(TimeZoneConfig.getZoneId()).toLocalDate();
			}
			String defaultTitle = buildDefaultTitle(course, lectureNumber, lectureNoteId, notes);
			String finalTitle = (customTitle != null && !customTitle.isBlank()) ? customTitle.trim() : defaultTitle;
			String desc = "Auto-generated from " + notes.size() + " lecture note(s) of " + course.getTitle()
					+ (course.getSemester() != null && !course.getSemester().isBlank() ? " (" + course.getSemester() + ")" : "")
					+ ".";

			plan = new LearningPlan(finalTitle, course, effectiveTarget, desc);
			plan.setStatus(StatusEnum.IN_PROGRESS);
			plan = planRepo.save(plan);
		}

		List<LocalDate> pacedDates = computePacedTargetDates(
				drafts.size(), LocalDate.now(TimeZoneConfig.getZoneId()), plan.getTargetDate());

		List<LearningPlanTopic> createdTopics = new ArrayList<>(drafts.size());
		for (int i = 0; i < drafts.size(); i++) {
			DraftTopic d = drafts.get(i);
			LectureNote linkedNote = null;
			if (d.lectureNoteId() != null) {
				linkedNote = noteById.get(d.lectureNoteId());
			}
			if (linkedNote == null && d.lectureNumber() != null) {
				linkedNote = noteByLectureNumber.get(d.lectureNumber());
			}
			if (linkedNote == null && notes.size() == 1) {
				linkedNote = notes.getFirst();
			}

			LearningPlanTopic topic = new LearningPlanTopic();
			topic.setLearningPlan(plan);
			topic.setLectureNote(linkedNote);
			topic.setTitle(d.title());
			topic.setDetails(d.details());
			topic.setSortOrder(startOrder + i);
			topic.setPriority((short) Math.max(1, Math.min(5, d.priority())));
			topic.setStatus(LearningTopicStatus.TODO);
			topic.setEstimatedMinutes(d.estimatedMinutes() > 0 ? d.estimatedMinutes() : 45);
			topic.setTargetDate(i < pacedDates.size() ? pacedDates.get(i) : null);
			createdTopics.add(topic);
		}

		List<LearningPlanTopic> savedTopics = topicRepo.saveAll(createdTopics);
		return new GenerationResult(plan, savedTopics, mode, notes.size(), fallbackReason);
	}

	private List<LectureNote> resolveSourceNotes(
			Long courseId,
			@Nullable Integer lectureNumber,
			@Nullable UUID lectureNoteId) {
		if (lectureNoteId != null) {
			LectureNote single = lectureNoteRepo.findById(lectureNoteId)
					.orElseThrow(() -> new IllegalArgumentException("Lecture note not found: " + lectureNoteId));
			if (single.getCourse() == null || !courseId.equals(single.getCourse().getId())) {
				throw new IllegalArgumentException("Lecture note " + lectureNoteId + " does not belong to course " + courseId);
			}
			return List.of(single);
		}
		List<LectureNote> all = new ArrayList<>(lectureNoteRepo.findByCourseIdOrderByLectureNumberAsc(courseId));
		all.sort(Comparator.comparing(LectureNote::getLectureNumber, Comparator.nullsLast(Comparator.naturalOrder()))
				.thenComparing(LectureNote::getLectureDate, Comparator.nullsLast(Comparator.naturalOrder()))
				.thenComparing(LectureNote::getTitle, String.CASE_INSENSITIVE_ORDER));
		if (lectureNumber != null) {
			return all.stream()
					.filter(n -> lectureNumber.equals(n.getLectureNumber()))
					.toList();
		}
		return all;
	}

	private static String buildDefaultTitle(
			Course course,
			@Nullable Integer lectureNumber,
			@Nullable UUID lectureNoteId,
			List<LectureNote> notes) {
		if (lectureNoteId != null && notes.size() == 1) {
			LectureNote n = notes.getFirst();
			String prefix = n.getLectureNumber() != null ? ("VL #" + n.getLectureNumber() + " – ") : "";
			return "Lernplan: " + course.getTitle() + " (" + prefix + n.getTitle() + ")";
		}
		if (lectureNumber != null) {
			return "Lernplan: " + course.getTitle() + " – Vorlesung #" + lectureNumber;
		}
		return "Lernplan: " + course.getTitle();
	}

	private List<DraftTopic> generateWithAi(ChatModel model, Course course, List<LectureNote> notes) throws Exception {
		String systemPrompt = """
				You are an academic study-plan generator for Simon's Life Manager (SLM).
				Given a university course and its recorded lecture notes, synthesize a clear, actionable learning plan (Lernplan) of concrete subject-matter topics to master for the exam.
				Use the same language as the lecture notes (German if notes are in German, otherwise English).
				Respond ONLY with a valid JSON array (no prose before or after). Each array element must be an object with:
				- "title": concise topic name (string, required)
				- "details": short Markdown bullet list of concrete concepts, definitions, formulas, or exercises to study (string)
				- "priority": integer 1..5 (5 = highest exam relevance)
				- "estimatedMinutes": realistic study time in minutes (integer, 15..240)
				- "lectureNumber": integer matching the source lecture number (or null)
				""";

		String userPrompt = buildAiUserPrompt(course, notes);
		ChatResponse response = model.call(new Prompt(List.of(
				new SystemMessage(systemPrompt),
				new UserMessage(userPrompt))));
		@Nullable String rawReply = (response != null && response.getResult() != null
				&& response.getResult().getOutput() != null)
				? response.getResult().getOutput().getText()
				: null;

		if (rawReply == null || rawReply.isBlank()) {
			return List.of();
		}
		return parseAiJsonDrafts(rawReply);
	}

	String buildAiUserPrompt(Course course, List<LectureNote> notes) {
		StringBuilder sb = new StringBuilder();
		sb.append("Course: ").append(course.getTitle());
		if (course.getCode() != null && !course.getCode().isBlank()) {
			sb.append(" (").append(course.getCode()).append(")");
		}
		if (course.getSemester() != null && !course.getSemester().isBlank()) {
			sb.append(" | Semester: ").append(course.getSemester());
		}
		if (course.getExamDate() != null) {
			sb.append(" | Exam Date: ").append(course.getExamDate().toLocalDate());
		}
		sb.append("\n");
		if (course.getSyllabus() != null && !course.getSyllabus().isBlank()) {
			sb.append("Syllabus: ").append(truncate(course.getSyllabus().trim(), 1500)).append("\n");
		}
		sb.append("\nRecorded Lecture Notes:\n");

		int budgetPerNote = Math.max(800, (MAX_PROMPT_CHARS - sb.length()) / Math.max(1, notes.size()));
		for (LectureNote n : notes) {
			sb.append("---\n");
			sb.append("Lecture #").append(n.getLectureNumber() != null ? n.getLectureNumber() : 0)
					.append(": ").append(n.getTitle()).append("\n");
			if (n.getExamRelevanceRating() != null) {
				sb.append("Exam Relevance: ").append(n.getExamRelevanceRating()).append("/5\n");
			}
			if (n.getKeyConcepts() != null && !n.getKeyConcepts().isBlank()) {
				sb.append("Key Concepts: ").append(n.getKeyConcepts().trim()).append("\n");
			}
			if (n.getSummary() != null && !n.getSummary().isBlank()) {
				sb.append("Summary: ").append(n.getSummary().trim()).append("\n");
			}
			if (Boolean.TRUE.equals(n.getHasHomework()) && n.getHomeworkTodo() != null && !n.getHomeworkTodo().isBlank()) {
				sb.append("Homework: ").append(n.getHomeworkTodo().trim()).append("\n");
			}
			if (n.getContentMarkdown() != null && !n.getContentMarkdown().isBlank()) {
				sb.append("Notes:\n").append(truncate(n.getContentMarkdown().trim(), budgetPerNote)).append("\n");
			}
		}
		return sb.toString();
	}

	List<DraftTopic> parseAiJsonDrafts(String rawReply) throws Exception {
		String json = extractJsonArray(rawReply);
		JsonNode root = objectMapper.readTree(json);
		if (!root.isArray()) {
			return List.of();
		}
		List<DraftTopic> result = new ArrayList<>();
		for (JsonNode node : root) {
			if (!node.isObject()) {
				continue;
			}
			String title = node.hasNonNull("title") ? node.get("title").asString("").trim() : "";
			if (title.isEmpty()) {
				continue;
			}
			String details = node.hasNonNull("details") ? node.get("details").asString("").trim() : null;
			if (details != null && details.isEmpty()) {
				details = null;
			}
			int priority = node.hasNonNull("priority") ? node.get("priority").asInt(3) : 3;
			int minutes = node.hasNonNull("estimatedMinutes") ? node.get("estimatedMinutes").asInt(45) : 45;
			Integer lectureNum = (node.hasNonNull("lectureNumber") && node.get("lectureNumber").isNumber())
					? node.get("lectureNumber").asInt()
					: null;
			result.add(new DraftTopic(
					title,
					details,
					Math.max(1, Math.min(5, priority)),
					Math.max(15, Math.min(240, minutes)),
					lectureNum,
					null));
		}
		return result;
	}

	List<DraftTopic> extractStructuredDrafts(List<LectureNote> notes) {
		List<DraftTopic> drafts = new ArrayList<>();
		for (LectureNote note : notes) {
			int prio = note.getExamRelevanceRating() != null
					? Math.max(1, Math.min(5, note.getExamRelevanceRating()))
					: 3;
			String prefix = note.getLectureNumber() != null ? ("VL " + note.getLectureNumber() + ": ") : "";
			List<MarkdownSection> sections = parseMarkdownSections(note.getContentMarkdown());

			if (!sections.isEmpty()) {
				for (MarkdownSection sec : sections) {
					StringBuilder details = new StringBuilder();
					if (!sec.body().isBlank()) {
						details.append(truncate(sec.body().trim(), 1200));
					}
					if (note.getKeyConcepts() != null && !note.getKeyConcepts().isBlank() && drafts.isEmpty()) {
						if (!details.isEmpty()) {
							details.append("\n\n");
						}
						details.append("**Key Concepts:** ").append(note.getKeyConcepts().trim());
					}
					int minutes = estimateMinutes(sec.body().length());
					drafts.add(new DraftTopic(
							prefix + sec.heading(),
							details.isEmpty() ? null : details.toString(),
							prio,
							minutes,
							note.getLectureNumber(),
							note.getId()));
				}
			} else {
				StringBuilder details = new StringBuilder();
				if (note.getSummary() != null && !note.getSummary().isBlank()) {
					details.append(note.getSummary().trim());
				}
				if (note.getKeyConcepts() != null && !note.getKeyConcepts().isBlank()) {
					if (!details.isEmpty()) {
						details.append("\n\n");
					}
					details.append("**Key Concepts:**\n");
					for (String concept : note.getKeyConcepts().split(",", -1)) {
						String trimmed = concept.trim();
						if (!trimmed.isEmpty()) {
							details.append("- ").append(trimmed).append("\n");
						}
					}
				}
				if (note.getContentMarkdown() != null && !note.getContentMarkdown().isBlank()) {
					if (!details.isEmpty()) {
						details.append("\n");
					}
					details.append(truncate(note.getContentMarkdown().trim(), 1000));
				}
				int bodyLen = (note.getContentMarkdown() != null ? note.getContentMarkdown().length() : 0)
						+ (note.getSummary() != null ? note.getSummary().length() : 0);
				drafts.add(new DraftTopic(
						prefix + note.getTitle().trim(),
						details.isEmpty() ? null : details.toString().trim(),
						prio,
						estimateMinutes(bodyLen),
						note.getLectureNumber(),
						note.getId()));
			}

			if (Boolean.TRUE.equals(note.getHasHomework())
					&& note.getHomeworkTodo() != null && !note.getHomeworkTodo().isBlank()) {
				drafts.add(new DraftTopic(
						prefix + "Übung / Homework – " + note.getTitle().trim(),
						note.getHomeworkTodo().trim(),
						Math.min(5, prio + 1),
						45,
						note.getLectureNumber(),
						note.getId()));
			}
		}
		return drafts;
	}

	private record MarkdownSection(String heading, String body) {
	}

	private static List<MarkdownSection> parseMarkdownSections(@Nullable String markdown) {
		if (markdown == null || markdown.isBlank()) {
			return List.of();
		}
		List<MarkdownSection> sections = new ArrayList<>();
		String currentHeading = null;
		StringBuilder currentBody = new StringBuilder();
		boolean inCodeFence = false;

		for (String line : markdown.split("\\r?\\n", -1)) {
			String trimmed = line.trim();
			if (trimmed.startsWith("```")) {
				inCodeFence = !inCodeFence;
			}
			if (!inCodeFence) {
				Matcher m = MARKDOWN_HEADING.matcher(line);
				if (m.matches()) {
					if (currentHeading != null) {
						sections.add(new MarkdownSection(currentHeading, currentBody.toString().trim()));
					}
					currentHeading = m.group(2).trim();
					currentBody.setLength(0);
					continue;
				}
			}
			if (currentHeading != null) {
				currentBody.append(line).append("\n");
			}
		}
		if (currentHeading != null) {
			sections.add(new MarkdownSection(currentHeading, currentBody.toString().trim()));
		}
		return sections;
	}

	static List<LocalDate> computePacedTargetDates(int topicCount, LocalDate today, @Nullable LocalDate planTargetDate) {
		if (topicCount <= 0 || planTargetDate == null || !planTargetDate.isAfter(today)) {
			return List.of();
		}
		LocalDate lastStudyDay = planTargetDate.isAfter(today.plusDays(1)) ? planTargetDate.minusDays(1) : planTargetDate;
		long spanDays = Math.max(0L, ChronoUnit.DAYS.between(today, lastStudyDay));
		List<LocalDate> dates = new ArrayList<>(topicCount);
		if (topicCount == 1 || spanDays == 0) {
			for (int i = 0; i < topicCount; i++) {
				dates.add(lastStudyDay);
			}
			return dates;
		}
		for (int i = 0; i < topicCount; i++) {
			long offset = Math.round((double) i * spanDays / (topicCount - 1));
			dates.add(today.plusDays(offset));
		}
		return dates;
	}

	private static String extractJsonArray(String raw) {
		String trimmed = raw.trim();
		int start = trimmed.indexOf('[');
		int end = trimmed.lastIndexOf(']');
		if (start >= 0 && end > start) {
			return trimmed.substring(start, end + 1);
		}
		return trimmed;
	}

	private static int estimateMinutes(int charLength) {
		if (charLength >= 1500) {
			return 90;
		}
		if (charLength >= 600) {
			return 60;
		}
		if (charLength >= 200) {
			return 45;
		}
		return 30;
	}

	private static String truncate(String s, int maxLen) {
		if (s.length() <= maxLen) {
			return s;
		}
		return s.substring(0, Math.max(0, maxLen - 3)).trim() + "...";
	}

	public static String describeException(Throwable ex) {
		String top = ex.getClass().getSimpleName() + (ex.getMessage() != null ? ": " + ex.getMessage() : "");
		Throwable root = ex;
		int depth = 0;
		while (root.getCause() != null && !Objects.equals(root.getCause(), root) && depth < 16) {
			root = root.getCause();
			depth++;
		}
		if (Objects.equals(root, ex)) {
			return top;
		}
		String rootMsg = root.getClass().getSimpleName() + (root.getMessage() != null ? ": " + root.getMessage() : "");
		return top + " (cause: " + rootMsg + ")";
	}
}
