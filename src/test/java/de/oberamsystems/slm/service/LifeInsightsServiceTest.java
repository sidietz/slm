package de.oberamsystems.slm.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.CodingSession;
import de.oberamsystems.slm.model.MeditationSession;
import de.oberamsystems.slm.model.Mood;
import de.oberamsystems.slm.model.Session;
import de.oberamsystems.slm.model.SleepSession;
import de.oberamsystems.slm.model.SportSession;
import de.oberamsystems.slm.service.LifeInsightsService.CorrelationInsight;
import de.oberamsystems.slm.service.LifeInsightsService.PillarBucket;

class LifeInsightsServiceTest {

	@Test
	void enforcesFourPillarsAndNetFocusedTimePurityExcludingSleepAndMeditation() {
		ZoneId zone = TimeZoneConfig.getZoneId();
		LocalDate today = LocalDate.of(2026, 12, 25);
		OffsetDateTime start = today.atTime(9, 0).atZone(zone).toOffsetDateTime();

		CodingSession coding = new CodingSession();
		coding.setStart(start);
		coding.setEnd(start.plusHours(3));
		coding.setBreakDuration(Duration.ofMinutes(30)); // 2.5h net productivity

		SleepSession sleep = new SleepSession();
		sleep.setStart(start.minusHours(8));
		sleep.setEnd(start); // 8.0h wellness (must NOT count in productivity)

		MeditationSession med = new MeditationSession();
		med.setStart(start.plusHours(4));
		med.setEnd(start.plusHours(4).plusMinutes(30)); // 0.5h wellness (must NOT count in productivity)

		SportSession sport = new SportSession();
		sport.setStart(start.plusHours(6));
		sport.setEnd(start.plusHours(7)); // 1.0h sport

		assertTrue(LifeInsightsService.isProductivitySession(coding));
		assertFalse(LifeInsightsService.isProductivitySession(sleep));
		assertFalse(LifeInsightsService.isProductivitySession(med));
		assertFalse(LifeInsightsService.isProductivitySession(sport));

		List<Session> sessions = List.of(coding, sleep, med, sport);
		List<PillarBucket> buckets = LifeInsightsService.buildPillarTrend("7D", today.minusDays(6), today, sessions, zone);
		PillarBucket todayBucket = buckets.getLast();
		assertEquals(2.5, todayBucket.productivityHours(), 0.01);
		assertEquals(1.0, todayBucket.sportHours(), 0.01);
		assertEquals(8.5, todayBucket.wellnessHours(), 0.01);
		assertEquals(0.0, todayBucket.leisureHours(), 0.01);
	}

	@Test
	void computesPearsonCorrelationSparseGuardAndActiveStreak() {
		LocalDate today = LocalDate.of(2026, 12, 25);
		assertEquals(3, LifeInsightsService.computeActiveStreak(
				Set.of(today, today.minusDays(1), today.minusDays(2), today.minusDays(5)), today));
		assertEquals(2, LifeInsightsService.computeActiveStreak(
				Set.of(today.minusDays(1), today.minusDays(2)), today));
		assertEquals(0, LifeInsightsService.computeActiveStreak(
				Set.of(today.minusDays(3)), today));

		// Positive linear correlation between sleep and happiness across 6 paired days
		Map<LocalDate, Double> sleep = new HashMap<>();
		Map<LocalDate, List<Mood>> moods = new HashMap<>();
		Map<LocalDate, Double> focus = new HashMap<>();
		for (int i = 0; i < 6; i++) {
			LocalDate d = today.minusDays(i);
			double slp = 5.5 + i * 0.6; // 5.5 .. 8.5h
			int hap = 4 + i; // 4 .. 9
			sleep.put(d, slp);
			moods.put(d, List.of(new Mood(null, d, hap, 7, 5)));
			focus.put(d, 3.0 + i * 0.5);
		}

		List<CorrelationInsight> insights = LifeInsightsService.buildCorrelations(
				today.minusDays(10), today, sleep, moods, focus, Set.of(today, today.minusDays(2)));
		CorrelationInsight sleepMood = insights.stream()
				.filter(c -> "SLEEP_MOOD".equals(c.key()))
				.findFirst()
				.orElseThrow();
		assertTrue(sleepMood.sufficientData());
		assertNotNull(sleepMood.pearsonR());
		assertTrue(sleepMood.pearsonR() > 0.95);
		assertEquals("POSITIVE", sleepMood.direction());

		// Sparse data guard (< 5 days)
		List<CorrelationInsight> sparse = LifeInsightsService.buildCorrelations(
				today.minusDays(10), today, Map.of(today, 8.0), Map.of(today, List.of(new Mood(null, today, 8, 8, 3))),
				Map.of(), Set.of());
		assertFalse(sparse.getFirst().sufficientData());
	}
}
