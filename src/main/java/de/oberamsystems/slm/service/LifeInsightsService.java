package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.CodingSession;
import de.oberamsystems.slm.model.FreelanceSession;
import de.oberamsystems.slm.model.GamingSession;
import de.oberamsystems.slm.model.Habit;
import de.oberamsystems.slm.model.HabitEntry;
import de.oberamsystems.slm.model.HabitEntryRepository;
import de.oberamsystems.slm.model.HabitRepository;
import de.oberamsystems.slm.model.LearningPlanTopic;
import de.oberamsystems.slm.model.LearningPlanTopicRepository;
import de.oberamsystems.slm.model.LearningSession;
import de.oberamsystems.slm.model.LearningTopicStatus;
import de.oberamsystems.slm.model.LectureSession;
import de.oberamsystems.slm.model.MeditationSession;
import de.oberamsystems.slm.model.Mood;
import de.oberamsystems.slm.model.MoodRepository;
import de.oberamsystems.slm.model.ReadingSession;
import de.oberamsystems.slm.model.Session;
import de.oberamsystems.slm.model.SessionRepository;
import de.oberamsystems.slm.model.SleepSession;
import de.oberamsystems.slm.model.SportSession;
import de.oberamsystems.slm.model.WorkingSession;
import de.oberamsystems.slm.service.AccountingReportService.DateWindow;
import de.oberamsystems.slm.service.AccountingReportService.FinancialReport;

@Service
public class LifeInsightsService {

	private static final int MIN_CORRELATION_SAMPLES = 5;
	private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("dd.MM");
	private static final DateTimeFormatter ISO_MONTH = DateTimeFormatter.ofPattern("yyyy-MM");

	public record PillarBucket(
			String label,
			double productivityHours,
			double sportHours,
			double wellnessHours,
			double leisureHours) {
	}

	public record DailyWellnessPoint(
			String date,
			@Nullable Double sleepHours,
			@Nullable Double happiness,
			@Nullable Double stress,
			double focusHours) {
	}

	public record HeatmapCell(
			String date,
			int completedCount,
			int totalHabits,
			int level) {
	}

	public record HabitStreakRow(
			Long habitId,
			String name,
			int currentStreakDays,
			int completionsInPeriod,
			double completionRatePercent) {
	}

	public record CorrelationInsight(
			String key,
			String title,
			String summary,
			@Nullable Double pearsonR,
			int sampleSize,
			boolean sufficientData,
			String direction) {
	}

	public record FinanceSnapshot(
			boolean available,
			BigDecimal income,
			BigDecimal expense,
			BigDecimal netSavings,
			BigDecimal savingsRatePercent) {

		public static FinanceSnapshot unavailable() {
			return new FinanceSnapshot(false, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
		}
	}

	public record LifeInsightsReport(
			String rangeKey,
			String rangeLabel,
			LocalDate fromDate,
			LocalDate toDate,
			double productivityHours,
			double productivityHoursDelta,
			double sportHours,
			int sportSessionCount,
			@Nullable Double avgSleepHours,
			@Nullable Double avgSleepQuality,
			double meditationHours,
			double gamingHours,
			@Nullable Double avgHappiness,
			@Nullable Double avgImpetus,
			@Nullable Double avgStress,
			int moodEntryCount,
			double habitCompletionRatePercent,
			int longestActiveHabitStreak,
			int totalHabitCount,
			int topicsMasteredInPeriod,
			FinanceSnapshot finance,
			List<PillarBucket> pillarTrend,
			List<DailyWellnessPoint> dailyWellness,
			List<HeatmapCell> habitHeatmap,
			List<HabitStreakRow> habitLeaderboard,
			List<CorrelationInsight> correlations) {
	}

	private final SessionRepository sessionRepo;
	private final MoodRepository moodRepo;
	private final HabitRepository habitRepo;
	private final HabitEntryRepository habitEntryRepo;
	private final LearningPlanTopicRepository learningPlanTopicRepo;
	private final @Nullable AccountingReportService accountingReportService;

	@Autowired
	public LifeInsightsService(
			SessionRepository sessionRepo,
			MoodRepository moodRepo,
			HabitRepository habitRepo,
			HabitEntryRepository habitEntryRepo,
			LearningPlanTopicRepository learningPlanTopicRepo,
			@Autowired(required = false) @Nullable AccountingReportService accountingReportService) {
		this.sessionRepo = sessionRepo;
		this.moodRepo = moodRepo;
		this.habitRepo = habitRepo;
		this.habitEntryRepo = habitEntryRepo;
		this.learningPlanTopicRepo = learningPlanTopicRepo;
		this.accountingReportService = accountingReportService;
	}

	@Transactional(readOnly = true)
	public LifeInsightsReport buildInsights(@Nullable String rawRange) {
		ZoneId zone = TimeZoneConfig.getZoneId();
		LocalDate today = LocalDate.now(zone);
		String rangeKey = normalizeRangeKey(rawRange);

		LocalDate fromDate = switch (rangeKey) {
			case "7D" -> today.minusDays(6);
			case "90D" -> today.minusDays(89);
			case "YTD" -> LocalDate.of(today.getYear(), 1, 1);
			case "1Y" -> today.minusDays(364);
			default -> today.minusDays(29);
		};
		String rangeLabel = switch (rangeKey) {
			case "7D" -> "Last 7 Days";
			case "90D" -> "Last 90 Days";
			case "YTD" -> "Year to Date";
			case "1Y" -> "Last 12 Months";
			default -> "Last 30 Days";
		};

		long periodDays = ChronoUnit.DAYS.between(fromDate, today) + 1;
		LocalDate prevFromDate = fromDate.minusDays(periodDays);
		LocalDate prevToDate = fromDate.minusDays(1);

		OffsetDateTime queryFrom = prevFromDate.atStartOfDay(zone).toOffsetDateTime();
		OffsetDateTime queryTo = today.plusDays(1).atStartOfDay(zone).toOffsetDateTime();

		List<Session> windowSessions = sessionRepo.findByStartBetween(queryFrom, queryTo);
		List<Session> currentSessions = new ArrayList<>();
		List<Session> previousSessions = new ArrayList<>();
		for (Session s : windowSessions) {
			if (s.getStart() == null) {
				continue;
			}
			LocalDate d = s.getStart().atZoneSameInstant(zone).toLocalDate();
			if (!d.isBefore(fromDate) && !d.isAfter(today)) {
				currentSessions.add(s);
			} else if (!d.isBefore(prevFromDate) && !d.isAfter(prevToDate)) {
				previousSessions.add(s);
			}
		}

		// ADR 011 & ADR 012: Strict Four Pillars separation & Net Focused Time purity
		double prodHours = round1(sumProductivityHours(currentSessions));
		double prevProdHours = round1(sumProductivityHours(previousSessions));
		double prodDelta = round1(prodHours - prevProdHours);

		double sportHours = 0.0;
		int sportCount = 0;
		double sleepHoursSum = 0.0;
		int sleepCount = 0;
		double sleepQualitySum = 0.0;
		int sleepQualityCount = 0;
		double meditationHours = 0.0;
		double gamingHours = 0.0;

		Map<LocalDate, Double> focusHoursByDay = new HashMap<>();
		Map<LocalDate, Double> sleepHoursByDay = new HashMap<>();
		Set<LocalDate> sportDays = new HashSet<>();

		for (Session s : currentSessions) {
			double h = extractEffectiveHours(s);
			LocalDate day = s.getStart().atZoneSameInstant(zone).toLocalDate();
			if (isProductivitySession(s)) {
				focusHoursByDay.merge(day, h, Double::sum);
			} else if (s instanceof SportSession) {
				sportHours += h;
				sportCount++;
				sportDays.add(day);
			} else if (s instanceof SleepSession) {
				if (h > 0) {
					LocalDate wakeDay = s.getEnd() != null
							? s.getEnd().atZoneSameInstant(zone).toLocalDate()
							: day;
					sleepHoursSum += h;
					sleepCount++;
					sleepHoursByDay.merge(wakeDay, h, Double::sum);
				}
				if (s.getFocusRating() != null && s.getFocusRating() > 0) {
					sleepQualitySum += s.getFocusRating();
					sleepQualityCount++;
				}
			} else if (s instanceof MeditationSession) {
				meditationHours += h;
			} else if (s instanceof GamingSession) {
				gamingHours += h;
			}
		}

		Double avgSleep = sleepCount > 0 ? round2(sleepHoursSum / sleepCount) : null;
		Double avgSleepQual = sleepQualityCount > 0 ? round2(sleepQualitySum / sleepQualityCount) : null;

		// Mood aggregation
		Map<LocalDate, List<Mood>> moodsByDay = new HashMap<>();
		double happySum = 0.0;
		double impetusSum = 0.0;
		double stressSum = 0.0;
		int moodCount = 0;
		for (Mood m : moodRepo.findAll()) {
			if (m.getDate() != null && !m.getDate().isBefore(fromDate) && !m.getDate().isAfter(today)) {
				moodsByDay.computeIfAbsent(m.getDate(), k -> new ArrayList<>()).add(m);
				happySum += m.getHappiness();
				impetusSum += m.getImpetus();
				stressSum += m.getStress();
				moodCount++;
			}
		}
		Double avgHappiness = moodCount > 0 ? round2(happySum / moodCount) : null;
		Double avgImpetus = moodCount > 0 ? round2(impetusSum / moodCount) : null;
		Double avgStress = moodCount > 0 ? round2(stressSum / moodCount) : null;

		// Habits, 84-day Heatmap & Streaks
		List<Habit> habits = new ArrayList<>(habitRepo.findAll(Sort.by(Sort.Direction.ASC, "name")));
		List<HabitEntry> allHabitEntries = habitEntryRepo.findAll();
		Map<Long, Set<LocalDate>> datesByHabit = new HashMap<>();
		Map<LocalDate, Set<Long>> habitsByDate = new HashMap<>();
		for (HabitEntry e : allHabitEntries) {
			if (e.getHabit() == null || e.getHabit().getId() == null || e.getLastDone() == null) {
				continue;
			}
			LocalDate d = e.getLastDone().atZoneSameInstant(zone).toLocalDate();
			datesByHabit.computeIfAbsent(e.getHabit().getId(), k -> new HashSet<>()).add(d);
			habitsByDate.computeIfAbsent(d, k -> new HashSet<>()).add(e.getHabit().getId());
		}

		int totalHabits = habits.size();
		int totalPossibleChecks = (int) (totalHabits * periodDays);
		int actualChecksInPeriod = 0;
		int longestStreak = 0;
		List<HabitStreakRow> leaderboard = new ArrayList<>();
		for (Habit h : habits) {
			Long hId = h.getId();
			if (hId == null) {
				continue;
			}
			Set<LocalDate> doneDates = datesByHabit.getOrDefault(hId, Set.of());
			int inPeriod = 0;
			for (LocalDate d = fromDate; !d.isAfter(today); d = d.plusDays(1)) {
				if (doneDates.contains(d)) {
					inPeriod++;
				}
			}
			actualChecksInPeriod += inPeriod;
			int streak = computeActiveStreak(doneDates, today);
			longestStreak = Math.max(longestStreak, streak);
			double rate = periodDays > 0 ? round1((inPeriod * 100.0) / periodDays) : 0.0;
			leaderboard.add(new HabitStreakRow(hId, h.getName(), streak, inPeriod, rate));
		}
		leaderboard.sort(Comparator.comparingDouble(HabitStreakRow::completionRatePercent).reversed()
				.thenComparing(HabitStreakRow::name, String.CASE_INSENSITIVE_ORDER));
		double habitRate = totalPossibleChecks > 0 ? round1((actualChecksInPeriod * 100.0) / totalPossibleChecks) : 0.0;

		List<HeatmapCell> heatmap = buildHabitHeatmap(today, totalHabits, habitsByDate);

		// Learning plan velocity (topics mastered in period)
		int topicsMastered = 0;
		for (LearningPlanTopic topic : learningPlanTopicRepo.findAll()) {
			if (topic.getStatus() == LearningTopicStatus.MASTERED && topic.getLastReviewedAt() != null) {
				LocalDate revDay = topic.getLastReviewedAt().atZoneSameInstant(zone).toLocalDate();
				if (!revDay.isBefore(fromDate) && !revDay.isAfter(today)) {
					topicsMastered++;
				}
			}
		}

		// Finance snapshot (optional — degrades cleanly when no Accounting book exists)
		FinanceSnapshot finance = loadFinanceSnapshot(rangeKey, rangeLabel, fromDate, today);

		// Time-series charts
		List<PillarBucket> pillarTrend = buildPillarTrend(rangeKey, fromDate, today, currentSessions, zone);
		List<DailyWellnessPoint> dailyWellness = buildDailyWellnessSeries(
				fromDate, today, sleepHoursByDay, moodsByDay, focusHoursByDay);

		// Cross-domain statistical correlations
		List<CorrelationInsight> correlations = buildCorrelations(
				fromDate, today, sleepHoursByDay, moodsByDay, focusHoursByDay, sportDays);

		return new LifeInsightsReport(
				rangeKey,
				rangeLabel,
				fromDate,
				today,
				prodHours,
				prodDelta,
				round1(sportHours),
				sportCount,
				avgSleep,
				avgSleepQual,
				round1(meditationHours),
				round1(gamingHours),
				avgHappiness,
				avgImpetus,
				avgStress,
				moodCount,
				habitRate,
				longestStreak,
				totalHabits,
				topicsMastered,
				finance,
				pillarTrend,
				dailyWellness,
				heatmap,
				leaderboard,
				correlations);
	}

	private FinanceSnapshot loadFinanceSnapshot(String rangeKey, String rangeLabel, LocalDate fromDate, LocalDate toDate) {
		if (accountingReportService == null) {
			return FinanceSnapshot.unavailable();
		}
		try {
			FinancialReport rep = accountingReportService.buildReport(new DateWindow(rangeKey, fromDate, toDate, rangeLabel));
			return new FinanceSnapshot(
					true,
					rep.totalIncome(),
					rep.totalExpense(),
					rep.netSavings(),
					rep.savingsRatePercent());
		} catch (Exception ignored) {
			return FinanceSnapshot.unavailable();
		}
	}

	static List<PillarBucket> buildPillarTrend(
			String rangeKey,
			LocalDate fromDate,
			LocalDate toDate,
			List<Session> sessions,
			ZoneId zone) {
		Map<String, double[]> buckets = new LinkedHashMap<>();
		if ("7D".equals(rangeKey)) {
			for (LocalDate d = fromDate; !d.isAfter(toDate); d = d.plusDays(1)) {
				buckets.put(d.format(SHORT_DATE), new double[4]);
			}
		} else if ("YTD".equals(rangeKey) || "1Y".equals(rangeKey)) {
			YearMonth cursor = YearMonth.from(fromDate);
			YearMonth endYm = YearMonth.from(toDate);
			while (!cursor.isAfter(endYm)) {
				buckets.put(cursor.format(ISO_MONTH), new double[4]);
				cursor = cursor.plusMonths(1);
			}
		} else {
			LocalDate weekStart = fromDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
			while (!weekStart.isAfter(toDate)) {
				buckets.put(weekStart.format(SHORT_DATE), new double[4]);
				weekStart = weekStart.plusWeeks(1);
			}
		}

		for (Session s : sessions) {
			if (s.getStart() == null) {
				continue;
			}
			LocalDate d = s.getStart().atZoneSameInstant(zone).toLocalDate();
			String key;
			if ("7D".equals(rangeKey)) {
				key = d.format(SHORT_DATE);
			} else if ("YTD".equals(rangeKey) || "1Y".equals(rangeKey)) {
				key = YearMonth.from(d).format(ISO_MONTH);
			} else {
				key = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).format(SHORT_DATE);
			}
			double[] arr = buckets.get(key);
			if (arr == null) {
				continue;
			}
			double hrs = extractEffectiveHours(s);
			if (isProductivitySession(s)) {
				arr[0] += hrs;
			} else if (s instanceof SportSession) {
				arr[1] += hrs;
			} else if (s instanceof SleepSession || s instanceof MeditationSession) {
				arr[2] += hrs;
			} else if (s instanceof GamingSession) {
				arr[3] += hrs;
			}
		}

		List<PillarBucket> out = new ArrayList<>(buckets.size());
		for (Map.Entry<String, double[]> e : buckets.entrySet()) {
			double[] v = e.getValue();
			out.add(new PillarBucket(e.getKey(), round1(v[0]), round1(v[1]), round1(v[2]), round1(v[3])));
		}
		return out;
	}

	private static List<DailyWellnessPoint> buildDailyWellnessSeries(
			LocalDate fromDate,
			LocalDate toDate,
			Map<LocalDate, Double> sleepByDay,
			Map<LocalDate, List<Mood>> moodsByDay,
			Map<LocalDate, Double> focusByDay) {
		// Limit daily chart to last 45 days so Billboard.js stays readable
		LocalDate start = ChronoUnit.DAYS.between(fromDate, toDate) > 45 ? toDate.minusDays(44) : fromDate;
		List<DailyWellnessPoint> points = new ArrayList<>();
		for (LocalDate d = start; !d.isAfter(toDate); d = d.plusDays(1)) {
			Double sleep = sleepByDay.containsKey(d) ? round2(sleepByDay.get(d)) : null;
			List<Mood> dayMoods = moodsByDay.get(d);
			Double hap = null;
			Double str = null;
			if (dayMoods != null && !dayMoods.isEmpty()) {
				hap = round2(dayMoods.stream().mapToInt(Mood::getHappiness).average().orElse(0.0));
				str = round2(dayMoods.stream().mapToInt(Mood::getStress).average().orElse(0.0));
			}
			double focus = round2(focusByDay.getOrDefault(d, 0.0));
			points.add(new DailyWellnessPoint(d.toString(), sleep, hap, str, focus));
		}
		return points;
	}

	private static List<HeatmapCell> buildHabitHeatmap(
			LocalDate today,
			int totalHabits,
			Map<LocalDate, Set<Long>> habitsByDate) {
		List<HeatmapCell> cells = new ArrayList<>(84);
		LocalDate start = today.minusDays(83);
		for (LocalDate d = start; !d.isAfter(today); d = d.plusDays(1)) {
			int done = habitsByDate.getOrDefault(d, Set.of()).size();
			int level = 0;
			if (totalHabits > 0 && done > 0) {
				double ratio = (double) done / totalHabits;
				if (ratio >= 0.76) {
					level = 4;
				} else if (ratio >= 0.51) {
					level = 3;
				} else if (ratio >= 0.26) {
					level = 2;
				} else {
					level = 1;
				}
			}
			cells.add(new HeatmapCell(d.toString(), done, totalHabits, level));
		}
		return cells;
	}

	static List<CorrelationInsight> buildCorrelations(
			LocalDate fromDate,
			LocalDate toDate,
			Map<LocalDate, Double> sleepByDay,
			Map<LocalDate, List<Mood>> moodsByDay,
			Map<LocalDate, Double> focusByDay,
			Set<LocalDate> sportDays) {
		List<CorrelationInsight> list = new ArrayList<>();

		// 1. Sleep Duration vs. Happiness
		List<Double> sleepX = new ArrayList<>();
		List<Double> happyY = new ArrayList<>();
		double wellRestedHappy = 0.0;
		int wellRestedCnt = 0;
		double shortSleepHappy = 0.0;
		int shortSleepCnt = 0;

		for (LocalDate d = fromDate; !d.isAfter(toDate); d = d.plusDays(1)) {
			Double slp = sleepByDay.get(d);
			List<Mood> ms = moodsByDay.get(d);
			if (slp != null && ms != null && !ms.isEmpty()) {
				double hap = ms.stream().mapToInt(Mood::getHappiness).average().orElse(0.0);
				sleepX.add(slp);
				happyY.add(hap);
				if (slp >= 7.5) {
					wellRestedHappy += hap;
					wellRestedCnt++;
				} else if (slp < 7.0) {
					shortSleepHappy += hap;
					shortSleepCnt++;
				}
			}
		}
		if (sleepX.size() >= MIN_CORRELATION_SAMPLES) {
			Double r = computePearson(sleepX, happyY);
			String detail = (wellRestedCnt > 0 && shortSleepCnt > 0)
					? String.format(Locale.US, "Avg happiness %.1f/10 after >=7.5h sleep vs. %.1f/10 after <7h (r=%s, n=%d days).",
							wellRestedHappy / wellRestedCnt, shortSleepHappy / shortSleepCnt, formatR(r), sleepX.size())
					: String.format(Locale.US, "Sleep vs. Happiness correlation r=%s across %d paired days.", formatR(r), sleepX.size());
			list.add(new CorrelationInsight("SLEEP_MOOD", "Sleep Duration vs. Mood", detail, r, sleepX.size(), true, directionOf(r)));
		} else {
			list.add(new CorrelationInsight("SLEEP_MOOD", "Sleep Duration vs. Mood",
					"Need at least " + MIN_CORRELATION_SAMPLES + " days with both Sleep and Mood logged (currently " + sleepX.size() + ").",
					null, sleepX.size(), false, "NEUTRAL"));
		}

		// 2. Sport Days vs. Net Focused Time
		double sportFocusSum = 0.0;
		int sportDayCount = 0;
		double restFocusSum = 0.0;
		int restDayCount = 0;
		for (LocalDate d = fromDate; !d.isAfter(toDate); d = d.plusDays(1)) {
			Double focus = focusByDay.get(d);
			if (focus == null) {
				continue;
			}
			if (sportDays.contains(d)) {
				sportFocusSum += focus;
				sportDayCount++;
			} else {
				restFocusSum += focus;
				restDayCount++;
			}
		}
		int sportSample = sportDayCount + restDayCount;
		if (sportDayCount >= 2 && restDayCount >= 3 && sportSample >= MIN_CORRELATION_SAMPLES) {
			double avgSport = sportFocusSum / sportDayCount;
			double avgRest = restFocusSum / restDayCount;
			String dir = avgSport > avgRest + 0.25 ? "POSITIVE" : (avgSport < avgRest - 0.25 ? "NEGATIVE" : "NEUTRAL");
			String summary = String.format(Locale.US,
					"Avg %.1fh net focus on workout days (%d d) vs. %.1fh on rest days (%d d).",
					avgSport, sportDayCount, avgRest, restDayCount);
			list.add(new CorrelationInsight("SPORT_FOCUS", "Sport Days vs. Net Focused Time", summary, null, sportSample, true, dir));
		} else {
			list.add(new CorrelationInsight("SPORT_FOCUS", "Sport Days vs. Net Focused Time",
					"Log both workouts and focus sessions across at least " + MIN_CORRELATION_SAMPLES + " days to unlock comparison.",
					null, sportSample, false, "NEUTRAL"));
		}

		// 3. Focus Workload vs. Stress
		List<Double> focusX = new ArrayList<>();
		List<Double> stressY = new ArrayList<>();
		for (LocalDate d = fromDate; !d.isAfter(toDate); d = d.plusDays(1)) {
			Double focus = focusByDay.get(d);
			List<Mood> ms = moodsByDay.get(d);
			if (focus != null && ms != null && !ms.isEmpty()) {
				double st = ms.stream().mapToInt(Mood::getStress).average().orElse(0.0);
				focusX.add(focus);
				stressY.add(st);
			}
		}
		if (focusX.size() >= MIN_CORRELATION_SAMPLES) {
			Double r = computePearson(focusX, stressY);
			String summary = String.format(Locale.US,
					"Net Focus Hours vs. Stress correlation r=%s across %d paired days.",
					formatR(r), focusX.size());
			list.add(new CorrelationInsight("FOCUS_STRESS", "Focus Workload vs. Stress", summary, r, focusX.size(), true, directionOf(r)));
		} else {
			list.add(new CorrelationInsight("FOCUS_STRESS", "Focus Workload vs. Stress",
					"Need at least " + MIN_CORRELATION_SAMPLES + " days with both Focus Sessions and Mood logged (currently " + focusX.size() + ").",
					null, focusX.size(), false, "NEUTRAL"));
		}

		return list;
	}

	static int computeActiveStreak(Set<LocalDate> doneDates, LocalDate today) {
		if (doneDates.isEmpty()) {
			return 0;
		}
		LocalDate cursor = doneDates.contains(today) ? today : today.minusDays(1);
		int streak = 0;
		while (doneDates.contains(cursor)) {
			streak++;
			cursor = cursor.minusDays(1);
		}
		return streak;
	}

	static @Nullable Double computePearson(List<Double> xs, List<Double> ys) {
		int n = Math.min(xs.size(), ys.size());
		if (n < 2) {
			return null;
		}
		double meanX = xs.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
		double meanY = ys.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
		double num = 0.0;
		double denX = 0.0;
		double denY = 0.0;
		for (int i = 0; i < n; i++) {
			double dx = xs.get(i) - meanX;
			double dy = ys.get(i) - meanY;
			num += dx * dy;
			denX += dx * dx;
			denY += dy * dy;
		}
		if (denX == 0.0 || denY == 0.0) {
			return 0.0;
		}
		return round2(num / Math.sqrt(denX * denY));
	}

	static boolean isProductivitySession(Session s) {
		return s instanceof CodingSession
				|| s instanceof WorkingSession
				|| s instanceof FreelanceSession
				|| s instanceof LearningSession
				|| s instanceof ReadingSession
				|| s instanceof LectureSession;
	}

	private static double sumProductivityHours(List<Session> sessions) {
		double total = 0.0;
		for (Session s : sessions) {
			if (isProductivitySession(s)) {
				total += extractEffectiveHours(s);
			}
		}
		return total;
	}

	static double extractEffectiveHours(Session s) {
		Duration d = s.getNetDuration();
		if (d == null) {
			if (s.getStart() != null && s.getEnd() != null) {
				Duration gross = Duration.between(s.getStart(), s.getEnd());
				Duration brk = s.getBreakDuration() != null ? s.getBreakDuration() : Duration.ZERO;
				d = gross.minus(brk);
			} else {
				return 0.0;
			}
		}
		if (d.isNegative()) {
			return 0.0;
		}
		return d.toSeconds() / 3600.0;
	}

	private static String normalizeRangeKey(@Nullable String raw) {
		if (raw == null || raw.isBlank()) {
			return "30D";
		}
		String up = raw.trim().toUpperCase(Locale.ROOT);
		return switch (up) {
			case "7D", "30D", "90D", "YTD", "1Y" -> up;
			default -> "30D";
		};
	}

	private static String formatR(@Nullable Double r) {
		return r != null ? String.format(Locale.US, "%+.2f", r) : "n/a";
	}

	private static String directionOf(@Nullable Double r) {
		if (r == null) {
			return "NEUTRAL";
		}
		if (r >= 0.25) {
			return "POSITIVE";
		}
		if (r <= -0.25) {
			return "NEGATIVE";
		}
		return "NEUTRAL";
	}

	private static double round1(double v) {
		return BigDecimal.valueOf(v).setScale(1, RoundingMode.HALF_UP).doubleValue();
	}

	private static double round2(double v) {
		return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).doubleValue();
	}
}
