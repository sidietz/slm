package de.oberamsystems.slm.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import de.oberamsystems.slm.model.Course;
import de.oberamsystems.slm.model.CourseRepository;
import de.oberamsystems.slm.model.LearningPlan;
import de.oberamsystems.slm.model.LearningPlanRepository;
import de.oberamsystems.slm.model.LearningPlanTopic;
import de.oberamsystems.slm.model.LearningPlanTopicRepository;
import de.oberamsystems.slm.model.LectureNote;
import de.oberamsystems.slm.model.LectureNoteRepository;
import de.oberamsystems.slm.service.LearningPlanGeneratorService.DraftTopic;
import de.oberamsystems.slm.service.LearningPlanGeneratorService.GenerationMode;
import de.oberamsystems.slm.service.LearningPlanGeneratorService.GenerationResult;
import tools.jackson.databind.ObjectMapper;

class LearningPlanGeneratorServiceTest {

	@Test
	void extractsMarkdownHeadingsIgnoresCodeFencesAndAddsHomeworkTopic() {
		Course course = new Course("Distributed Systems", "CS401", "WS 2026/27", null, null);
		course.setId(1L);

		LectureNote note = new LectureNote(course, "Consensus Algorithms", 4, LocalDate.of(2026, 11, 10),
				"""
				## Paxos Basics
				Proposer, Acceptor, Learner roles.
				```python
				## Not a markdown heading inside code fence
				x = 1
				```
				### Raft Leader Election
				Terms, heartbeats, split vote mitigation.
				""");
		note.setId(UUID.randomUUID());
		note.setExamRelevanceRating(4);
		note.setKeyConcepts("Paxos, Raft, Quorum");
		note.setHasHomework(true);
		note.setHomeworkTodo("Implement Raft AppendEntries RPC");

		LearningPlanGeneratorService svc = new LearningPlanGeneratorService(
				mock(CourseRepository.class),
				mock(LectureNoteRepository.class),
				mock(LearningPlanRepository.class),
				mock(LearningPlanTopicRepository.class),
				new ObjectMapper());

		List<DraftTopic> drafts = svc.extractStructuredDrafts(List.of(note));
		assertEquals(3, drafts.size());
		assertEquals("VL 4: Paxos Basics", drafts.get(0).title());
		assertEquals(4, drafts.get(0).priority());
		assertEquals("VL 4: Raft Leader Election", drafts.get(1).title());
		assertTrue(drafts.get(2).title().contains("Homework"));
		assertEquals(5, drafts.get(2).priority());
		assertEquals(note.getId(), drafts.get(0).lectureNoteId());
	}

	@Test
	void computesEvenPacingBeforeExamDate() {
		LocalDate today = LocalDate.of(2026, 12, 25);
		LocalDate exam = LocalDate.of(2027, 1, 5); // 11 days later -> last study day Jan 4 (10-day span)

		List<LocalDate> dates = LearningPlanGeneratorService.computePacedTargetDates(3, today, exam);
		assertEquals(3, dates.size());
		assertEquals(LocalDate.of(2026, 12, 25), dates.get(0));
		assertEquals(LocalDate.of(2026, 12, 30), dates.get(1));
		assertEquals(LocalDate.of(2027, 1, 4), dates.get(2));
	}

	@Test
	void parsesAiJsonResponseAndFallsBackWhenLlmFails() {
		CourseRepository courseRepo = mock(CourseRepository.class);
		LectureNoteRepository noteRepo = mock(LectureNoteRepository.class);
		LearningPlanRepository planRepo = mock(LearningPlanRepository.class);
		LearningPlanTopicRepository topicRepo = mock(LearningPlanTopicRepository.class);

		Course course = new Course("Operating Systems", "IN2001", "WS 2026/27", null, null);
		course.setId(7L);
		LectureNote note = new LectureNote(course, "Virtual Memory", 6, LocalDate.of(2026, 12, 1),
				"## Page Tables\nMulti-level page tables and TLB misses.");
		note.setId(UUID.randomUUID());
		note.setExamRelevanceRating(5);

		when(courseRepo.findById(7L)).thenReturn(Optional.of(course));
		when(noteRepo.findByCourseIdOrderByLectureNumberAsc(7L)).thenReturn(List.of(note));
		when(planRepo.save(any(LearningPlan.class))).thenAnswer(inv -> {
			LearningPlan p = inv.getArgument(0);
			if (p.getId() == null) {
				p.setId(UUID.randomUUID());
			}
			return p;
		});
		when(topicRepo.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));

		LearningPlanGeneratorService svc = new LearningPlanGeneratorService(
				courseRepo, noteRepo, planRepo, topicRepo, new ObjectMapper());

		// 1. Mock AI returning fenced JSON
		ChatModel okModel = mock(ChatModel.class);
		String jsonReply = """
				```json
				[
				  {"title": "Multi-Level Page Tables", "details": "- Address translation\\n- Page table size math", "priority": 5, "estimatedMinutes": 60, "lectureNumber": 6},
				  {"title": "TLB & Page Fault Handling", "details": "- TLB hit ratio\\n- Page replacement LRU/Clock", "priority": 4, "estimatedMinutes": 45, "lectureNumber": 6}
				]
				```
				""";
		when(okModel.call(any(Prompt.class)))
				.thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(jsonReply)))));
		svc.setChatModelForTest(okModel);

		GenerationResult aiRes = svc.generateFromLectureNotes(7L, null, null, null, null, null, true);
		assertEquals(GenerationMode.AI, aiRes.mode());
		assertEquals(2, aiRes.generatedTopics().size());
		assertEquals("Multi-Level Page Tables", aiRes.generatedTopics().get(0).getTitle());
		assertEquals(note.getId(), aiRes.generatedTopics().get(0).getLectureNote().getId());

		// 2. Mock AI throwing wrapped SocketTimeoutException -> clean deterministic fallback with root-cause diagnostics
		ChatModel failingModel = mock(ChatModel.class);
		when(failingModel.call(any(Prompt.class)))
				.thenThrow(new RuntimeException("Request failed", new java.net.SocketTimeoutException("timeout")));
		svc.setChatModelForTest(failingModel);

		GenerationResult fallbackRes = svc.generateFromLectureNotes(7L, null, null, null, null, null, true);
		assertEquals(GenerationMode.STRUCTURED_FALLBACK, fallbackRes.mode());
		assertNotNull(fallbackRes.fallbackReason());
		assertTrue(fallbackRes.fallbackReason().contains("SocketTimeoutException"));
		assertFalse(fallbackRes.generatedTopics().isEmpty());
		assertEquals("VL 6: Page Tables", fallbackRes.generatedTopics().getFirst().getTitle());
	}
}
