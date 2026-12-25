package de.oberamsystems.slm.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import de.oberamsystems.slm.model.Course;
import de.oberamsystems.slm.model.CourseRepository;
import de.oberamsystems.slm.model.LearningPlan;
import de.oberamsystems.slm.model.LearningPlanGenerationJob;
import de.oberamsystems.slm.model.LearningPlanGenerationJobRepository;
import de.oberamsystems.slm.model.LearningPlanJobStatus;
import de.oberamsystems.slm.model.LectureNote;
import de.oberamsystems.slm.model.LectureNoteRepository;
import de.oberamsystems.slm.service.LearningPlanGeneratorService.GenerationMode;
import de.oberamsystems.slm.service.LearningPlanGeneratorService.GenerationResult;
import de.oberamsystems.slm.service.LearningPlanJobService.EnqueueResult;

class LearningPlanJobServiceTest {

	@Test
	void enforcesSingleActiveLlmWorkerWithFifoQueueAndDeduplicatesActiveTargets() throws Exception {
		Map<UUID, LearningPlanGenerationJob> store = new ConcurrentHashMap<>();
		LearningPlanGenerationJobRepository jobRepo = mockInMemoryJobRepo(store);
		CourseRepository courseRepo = mock(CourseRepository.class);
		LectureNoteRepository noteRepo = mock(LectureNoteRepository.class);
		LearningPlanGeneratorService generatorService = mock(LearningPlanGeneratorService.class);

		for (long id = 1L; id <= 3L; id++) {
			Course c = new Course("Course " + id, "C" + id, "WS 2026/27", null, null);
			c.setId(id);
			when(courseRepo.findById(id)).thenReturn(Optional.of(c));
			LectureNote n = new LectureNote(c, "Note " + id, 1, LocalDate.of(2026, 12, 1), "## Topic");
			n.setId(UUID.randomUUID());
			when(noteRepo.findByCourseIdOrderByLectureNumberAsc(id)).thenReturn(List.of(n));
		}

		CountDownLatch firstStarted = new CountDownLatch(1);
		CountDownLatch releaseFirst = new CountDownLatch(1);
		CountDownLatch allDone = new CountDownLatch(3);
		AtomicInteger currentActive = new AtomicInteger(0);
		AtomicInteger maxObservedActive = new AtomicInteger(0);
		List<Long> executionOrder = new CopyOnWriteArrayList<>();

		when(generatorService.generateFromLectureNotes(anyLong(), any(), any(), any(), any(), any(), anyBoolean()))
				.thenAnswer(inv -> {
					Long courseId = inv.getArgument(0);
					int active = currentActive.incrementAndGet();
					maxObservedActive.accumulateAndGet(active, Math::max);
					executionOrder.add(courseId);
					try {
						if (courseId == 1L) {
							firstStarted.countDown();
							assertTrue(releaseFirst.await(5, TimeUnit.SECONDS));
						} else {
							Thread.sleep(30);
						}
						LearningPlan plan = new LearningPlan("Plan " + courseId, null, null, null);
						plan.setId(UUID.randomUUID());
						return new GenerationResult(plan, List.of(), GenerationMode.AI, 1, null);
					} finally {
						currentActive.decrementAndGet();
						allDone.countDown();
					}
				});

		LearningPlanJobService service = new LearningPlanJobService(
				jobRepo, courseRepo, noteRepo, generatorService, null, 1, null);
		try {
			EnqueueResult r1 = service.enqueueJob(1L, null, null, null, null, null, true);
			assertFalse(r1.alreadyActive());
			assertTrue(firstStarted.await(5, TimeUnit.SECONDS));

			// Enqueue 2 and 3 while 1 is actively running
			EnqueueResult r2 = service.enqueueJob(2L, null, null, null, null, null, true);
			EnqueueResult r3 = service.enqueueJob(3L, null, null, null, null, null, true);
			assertEquals(1, r2.queuePosition());
			assertEquals(2, r3.queuePosition());

			// Duplicate enqueue for Course 2 returns alreadyActive=true without adding a 4th job
			EnqueueResult r2Dup = service.enqueueJob(2L, null, null, null, null, null, true);
			assertTrue(r2Dup.alreadyActive());
			assertEquals(r2.job().getId(), r2Dup.job().getId());
			assertEquals(3, store.size());

			// Release job 1 and wait for FIFO completion
			releaseFirst.countDown();
			assertTrue(allDone.await(10, TimeUnit.SECONDS));

			// Wait briefly for job 3's COMPLETED status update after generator returns
			long deadline = System.currentTimeMillis() + 3000;
			while (System.currentTimeMillis() < deadline
					&& store.get(r3.job().getId()).getStatus() != LearningPlanJobStatus.COMPLETED) {
				Thread.sleep(20);
			}

			assertEquals(1, maxObservedActive.get(), "At most 1 LLM job should run concurrently by default");
			assertEquals(List.of(1L, 2L, 3L), executionOrder, "Queued jobs must execute in FIFO order");
			assertEquals(LearningPlanJobStatus.COMPLETED, store.get(r1.job().getId()).getStatus());
			assertEquals(LearningPlanJobStatus.COMPLETED, store.get(r2.job().getId()).getStatus());
			assertEquals(LearningPlanJobStatus.COMPLETED, store.get(r3.job().getId()).getStatus());
		} finally {
			service.shutdown();
		}
	}

	@Test
	void cancelQueuedJobPreventsWorkerFromRunningIt() throws Exception {
		Map<UUID, LearningPlanGenerationJob> store = new ConcurrentHashMap<>();
		LearningPlanGenerationJobRepository jobRepo = mockInMemoryJobRepo(store);
		CourseRepository courseRepo = mock(CourseRepository.class);
		LectureNoteRepository noteRepo = mock(LectureNoteRepository.class);
		LearningPlanGeneratorService generatorService = mock(LearningPlanGeneratorService.class);

		Course c1 = new Course("Course 1", "C1", "WS 2026/27", null, null);
		c1.setId(1L);
		Course c2 = new Course("Course 2", "C2", "WS 2026/27", null, null);
		c2.setId(2L);
		when(courseRepo.findById(1L)).thenReturn(Optional.of(c1));
		when(courseRepo.findById(2L)).thenReturn(Optional.of(c2));
		when(noteRepo.findByCourseIdOrderByLectureNumberAsc(1L))
				.thenReturn(List.of(new LectureNote(c1, "N1", 1, LocalDate.of(2026, 12, 1), "Body")));
		when(noteRepo.findByCourseIdOrderByLectureNumberAsc(2L))
				.thenReturn(List.of(new LectureNote(c2, "N2", 1, LocalDate.of(2026, 12, 1), "Body")));

		CountDownLatch firstStarted = new CountDownLatch(1);
		CountDownLatch releaseFirst = new CountDownLatch(1);
		CountDownLatch firstFinished = new CountDownLatch(1);

		when(generatorService.generateFromLectureNotes(anyLong(), any(), any(), any(), any(), any(), anyBoolean()))
				.thenAnswer(inv -> {
					firstStarted.countDown();
					assertTrue(releaseFirst.await(5, TimeUnit.SECONDS));
					LearningPlan p = new LearningPlan("Done", c1, null, null);
					p.setId(UUID.randomUUID());
					firstFinished.countDown();
					return new GenerationResult(p, List.of(), GenerationMode.STRUCTURED_FALLBACK, 1, null);
				});

		LearningPlanJobService service = new LearningPlanJobService(
				jobRepo, courseRepo, noteRepo, generatorService, null, 1, null);
		try {
			service.enqueueJob(1L, null, null, null, null, null, false);
			assertTrue(firstStarted.await(5, TimeUnit.SECONDS));

			EnqueueResult queued = service.enqueueJob(2L, null, null, null, null, null, false);
			UUID queuedId = queued.job().getId();
			LearningPlanGenerationJob cancelled = service.cancelJob(queuedId);
			assertEquals(LearningPlanJobStatus.CANCELLED, cancelled.getStatus());

			releaseFirst.countDown();
			assertTrue(firstFinished.await(5, TimeUnit.SECONDS));
			Thread.sleep(100);

			// Generator must never be invoked for cancelled Course 2
			verify(generatorService, never())
					.generateFromLectureNotes(org.mockito.ArgumentMatchers.eq(2L), any(), any(), any(), any(), any(), anyBoolean());
			assertEquals(LearningPlanJobStatus.CANCELLED, store.get(queuedId).getStatus());
		} finally {
			service.shutdown();
		}
	}

	private static LearningPlanGenerationJobRepository mockInMemoryJobRepo(Map<UUID, LearningPlanGenerationJob> store) {
		LearningPlanGenerationJobRepository repo = mock(LearningPlanGenerationJobRepository.class);
		when(repo.save(any(LearningPlanGenerationJob.class))).thenAnswer(inv -> {
			LearningPlanGenerationJob j = inv.getArgument(0);
			if (j.getId() == null) {
				j.setId(UUID.randomUUID());
			}
			store.put(j.getId(), j);
			return j;
		});
		when(repo.saveAndFlush(any(LearningPlanGenerationJob.class))).thenAnswer(inv -> {
			LearningPlanGenerationJob j = inv.getArgument(0);
			if (j.getId() == null) {
				j.setId(UUID.randomUUID());
			}
			store.put(j.getId(), j);
			return j;
		});
		when(repo.findById(any(UUID.class))).thenAnswer(inv -> Optional.ofNullable(store.get(inv.getArgument(0))));
		when(repo.findWithDetailsById(any(UUID.class))).thenAnswer(inv -> Optional.ofNullable(store.get(inv.getArgument(0))));
		when(repo.findByStatusInOrderByCreatedAtAsc(any())).thenAnswer(inv -> {
			@SuppressWarnings("unchecked")
			var statuses = (java.util.Collection<LearningPlanJobStatus>) inv.getArgument(0);
			List<LearningPlanGenerationJob> list = new ArrayList<>();
			for (LearningPlanGenerationJob j : store.values()) {
				if (statuses.contains(j.getStatus())) {
					list.add(j);
				}
			}
			list.sort(Comparator.comparing(LearningPlanGenerationJob::getCreatedAt));
			return list;
		});
		return repo;
	}
}
