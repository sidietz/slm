package de.oberamsystems.slm.service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.Book;
import de.oberamsystems.slm.model.BookRepository;
import de.oberamsystems.slm.model.CodingSession;
import de.oberamsystems.slm.model.CodingSessionRepository;
import de.oberamsystems.slm.model.Course;
import de.oberamsystems.slm.model.CourseRepository;
import de.oberamsystems.slm.model.Game;
import de.oberamsystems.slm.model.GameRepository;
import de.oberamsystems.slm.model.GamingSession;
import de.oberamsystems.slm.model.GamingSessionRepository;
import de.oberamsystems.slm.model.LearningItem;
import de.oberamsystems.slm.model.LearningItemRepository;
import de.oberamsystems.slm.model.LearningSession;
import de.oberamsystems.slm.model.LearningSessionRepository;
import de.oberamsystems.slm.model.LectureActivityType;
import de.oberamsystems.slm.model.LectureSession;
import de.oberamsystems.slm.model.LectureSessionRepository;
import de.oberamsystems.slm.model.MeditationSession;
import de.oberamsystems.slm.model.MeditationSessionRepository;
import de.oberamsystems.slm.model.ReadingSession;
import de.oberamsystems.slm.model.ReadingSessionRepository;
import de.oberamsystems.slm.model.SalaryPeriod;
import de.oberamsystems.slm.model.Session;
import de.oberamsystems.slm.model.SessionRepository;
import de.oberamsystems.slm.model.SportSession;
import de.oberamsystems.slm.model.SportSessionRepository;
import de.oberamsystems.slm.model.SportType;
import de.oberamsystems.slm.model.SportTypeRepository;
import de.oberamsystems.slm.model.WorkingContract;
import de.oberamsystems.slm.model.WorkingContractRepository;
import de.oberamsystems.slm.model.WorkingSession;
import de.oberamsystems.slm.model.WorkingSessionRepository;
import de.oberamsystems.slm.util.CourseComparator;

@Service
public class SessionTimerService {

	public record StartTimerRequest(
			String sessionType,
			@Nullable String comment,
			@Nullable String project,
			@Nullable Long courseId,
			@Nullable String workingContractId,
			@Nullable Long learningItemId,
			@Nullable Long bookId,
			@Nullable Long sportTypeId,
			@Nullable Long gameId,
			@Nullable String activityType) {
	}

	public record ActiveTimerView(
			boolean active,
			@Nullable UUID sessionId,
			@Nullable String sessionType,
			@Nullable String label,
			@Nullable String status,
			boolean paused,
			@Nullable OffsetDateTime startTime,
			@Nullable OffsetDateTime pausedAt,
			long elapsedNetSeconds,
			long breakSeconds,
			@Nullable String comment) {

		public static ActiveTimerView inactive() {
			return new ActiveTimerView(false, null, null, null, null, false, null, null, 0L, 0L, null);
		}
	}

	private final SessionRepository sessionRepo;
	private final CodingSessionRepository codingRepo;
	private final WorkingSessionRepository workingRepo;
	private final WorkingContractRepository workingContractRepo;
	private final WorkingContractService workingContractService;
	private final LearningSessionRepository learningRepo;
	private final LearningItemRepository learningItemRepo;
	private final LectureSessionRepository lectureRepo;
	private final CourseRepository courseRepo;
	private final ReadingSessionRepository readingRepo;
	private final BookRepository bookRepo;
	private final MeditationSessionRepository meditationRepo;
	private final SportSessionRepository sportRepo;
	private final SportTypeRepository sportTypeRepo;
	private final GamingSessionRepository gamingRepo;
	private final GameRepository gameRepo;

	public SessionTimerService(
			SessionRepository sessionRepo,
			CodingSessionRepository codingRepo,
			WorkingSessionRepository workingRepo,
			WorkingContractRepository workingContractRepo,
			WorkingContractService workingContractService,
			LearningSessionRepository learningRepo,
			LearningItemRepository learningItemRepo,
			LectureSessionRepository lectureRepo,
			CourseRepository courseRepo,
			ReadingSessionRepository readingRepo,
			BookRepository bookRepo,
			MeditationSessionRepository meditationRepo,
			SportSessionRepository sportRepo,
			SportTypeRepository sportTypeRepo,
			GamingSessionRepository gamingRepo,
			GameRepository gameRepo) {
		this.sessionRepo = sessionRepo;
		this.codingRepo = codingRepo;
		this.workingRepo = workingRepo;
		this.workingContractRepo = workingContractRepo;
		this.workingContractService = workingContractService;
		this.learningRepo = learningRepo;
		this.learningItemRepo = learningItemRepo;
		this.lectureRepo = lectureRepo;
		this.courseRepo = courseRepo;
		this.readingRepo = readingRepo;
		this.bookRepo = bookRepo;
		this.meditationRepo = meditationRepo;
		this.sportRepo = sportRepo;
		this.sportTypeRepo = sportTypeRepo;
		this.gamingRepo = gamingRepo;
		this.gameRepo = gameRepo;
	}

	@Transactional(readOnly = true)
	public ActiveTimerView getActiveTimer() {
		Optional<Session> activeOpt = sessionRepo.findFirstByEndIsNullOrderByStartDesc();
		if (activeOpt.isEmpty()) {
			return ActiveTimerView.inactive();
		}
		return toActiveView(activeOpt.get(), OffsetDateTime.now(TimeZoneConfig.getZoneId()));
	}

	@Transactional
	public ActiveTimerView startTimer(StartTimerRequest req) {
		Optional<Session> existing = sessionRepo.findFirstByEndIsNullOrderByStartDesc();
		if (existing.isPresent()) {
			throw new IllegalStateException(
					"Another session timer is already running (" + resolveTypeKey(existing.get())
							+ "). Stop it before starting a new timer.");
		}

		String typeKey = req.sessionType() != null ? req.sessionType().trim().toUpperCase(Locale.ROOT) : "CODING";
		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId()).truncatedTo(ChronoUnit.SECONDS);
		@Nullable String cleanComment = trimToNull(req.comment());
		@Nullable String cleanProject = trimToNull(req.project());

		Session created = switch (typeKey) {
			case "CODING" -> {
				CodingSession s = new CodingSession();
				s.setProject(cleanProject != null ? cleanProject : "General");
				initRunning(s, now, cleanComment);
				yield codingRepo.save(s);
			}
			case "WORKING" -> {
				WorkingContract contract = resolveWorkingContract(req.workingContractId());
				LocalDate today = now.toLocalDate();
				SalaryPeriod period = workingContractService.resolveSalaryPeriodForDate(
						Objects.requireNonNull(contract.getId()), today);
				WorkingSession s = new WorkingSession();
				s.setWorkingContract(contract);
				s.setSalaryPeriod(period);
				s.setProject(cleanProject);
				initRunning(s, now, cleanComment);
				yield workingRepo.save(s);
			}
			case "LEARNING" -> {
				LearningSession s = new LearningSession();
				if (req.learningItemId() != null) {
					learningItemRepo.findById(req.learningItemId()).ifPresent(s::setLearningItem);
				}
				initRunning(s, now, cleanComment);
				yield learningRepo.save(s);
			}
			case "LECTURE" -> {
				LectureSession s = new LectureSession();
				if (req.courseId() != null) {
					courseRepo.findById(req.courseId()).ifPresent(s::setCourse);
				}
				LectureActivityType act = LectureActivityType.LEARNING;
				if (req.activityType() != null && !req.activityType().isBlank()) {
					try {
						act = LectureActivityType.valueOf(req.activityType().trim().toUpperCase(Locale.ROOT));
					} catch (IllegalArgumentException ignored) {
						act = LectureActivityType.LEARNING;
					}
				}
				s.setActivityType(act);
				s.setTopic(cleanProject != null ? cleanProject : cleanComment);
				initRunning(s, now, cleanComment);
				yield lectureRepo.save(s);
			}
			case "READING" -> {
				ReadingSession s = new ReadingSession();
				if (req.bookId() != null) {
					bookRepo.findById(req.bookId()).ifPresent(s::setBook);
				}
				initRunning(s, now, cleanComment);
				yield readingRepo.save(s);
			}
			case "MEDITATION" -> {
				MeditationSession s = new MeditationSession();
				initRunning(s, now, cleanComment);
				yield meditationRepo.save(s);
			}
			case "SPORT" -> {
				SportSession s = new SportSession();
				if (req.sportTypeId() != null) {
					sportTypeRepo.findById(req.sportTypeId()).ifPresent(s::setType);
				}
				initRunning(s, now, cleanComment);
				yield sportRepo.save(s);
			}
			case "GAMING" -> {
				Game game = req.gameId() != null
						? gameRepo.findById(req.gameId()).orElseThrow(() -> new IllegalArgumentException("Game not found: " + req.gameId()))
						: gameRepo.findAll(Sort.by(Sort.Direction.ASC, "title")).stream().findFirst()
								.orElseThrow(() -> new IllegalStateException("Create a game first before starting a gaming timer."));
				GamingSession s = new GamingSession();
				s.setGame(game);
				initRunning(s, now, cleanComment);
				yield gamingRepo.save(s);
			}
			default -> throw new IllegalArgumentException("Unsupported live timer session type: " + typeKey);
		};

		return toActiveView(created, now);
	}

	@Transactional
	public ActiveTimerView pauseTimer(UUID sessionId) {
		Session session = sessionRepo.findById(sessionId)
				.orElseThrow(() -> new IllegalArgumentException("Session not found: " + sessionId));
		if (session.getEnd() != null) {
			throw new IllegalStateException("Session is already completed.");
		}
		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId()).truncatedTo(ChronoUnit.SECONDS);
		if (!session.isPaused()) {
			session.setPausedAt(now);
			session.setStatus("PAUSED");
			session = sessionRepo.save(session);
		}
		return toActiveView(session, now);
	}

	@Transactional
	public ActiveTimerView resumeTimer(UUID sessionId) {
		Session session = sessionRepo.findById(sessionId)
				.orElseThrow(() -> new IllegalArgumentException("Session not found: " + sessionId));
		if (session.getEnd() != null) {
			throw new IllegalStateException("Session is already completed.");
		}
		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId()).truncatedTo(ChronoUnit.SECONDS);
		if (session.getPausedAt() != null) {
			Duration delta = Duration.between(session.getPausedAt(), now);
			if (!delta.isNegative()) {
				Duration existing = session.getBreakDuration() != null ? session.getBreakDuration() : Duration.ZERO;
				session.setBreakDuration(existing.plus(delta));
			}
			session.setPausedAt(null);
			session.setStatus("IN_PROGRESS");
			session = sessionRepo.save(session);
		}
		return toActiveView(session, now);
	}

	@Transactional
	public Map<String, Object> stopTimer(
			UUID sessionId,
			@Nullable Integer focusRating,
			@Nullable String outcomeSummary,
			@Nullable String comment) {
		Session session = sessionRepo.findById(sessionId)
				.orElseThrow(() -> new IllegalArgumentException("Session not found: " + sessionId));
		if (session.getEnd() != null) {
			throw new IllegalStateException("Session is already completed.");
		}
		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId()).truncatedTo(ChronoUnit.SECONDS);
		if (now.isBefore(session.getStart())) {
			now = session.getStart();
		}
		session.stop(now, null, focusRating, outcomeSummary, comment);
		session = sessionRepo.saveAndFlush(session);

		Duration gross = Duration.between(session.getStart(), Objects.requireNonNull(session.getEnd()));
		Duration brk = session.getBreakDuration() != null ? session.getBreakDuration() : Duration.ZERO;
		Duration net = gross.minus(brk);
		if (net.isNegative()) {
			net = Duration.ZERO;
		}

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("sessionId", String.valueOf(session.getId()));
		res.put("sessionType", resolveTypeKey(session));
		res.put("status", session.getStatus());
		res.put("start", session.getStart().toString());
		res.put("end", Objects.requireNonNull(session.getEnd()).toString());
		res.put("breakSeconds", brk.toSeconds());
		res.put("netSeconds", net.toSeconds());
		res.put("focusRating", session.getFocusRating());
		return res;
	}

	@Transactional(readOnly = true)
	public Map<String, Object> getQuickStartOptions() {
		Map<String, Object> opts = new LinkedHashMap<>();

		List<WorkingContract> contracts = workingContractRepo.findByActiveTrueOrderByStartDateDescTitleAsc();
		opts.put("workingContracts", contracts.stream().map(c -> Map.of(
				"id", String.valueOf(c.getId()),
				"label", c.getTitle() + (c.getEmployer() != null ? " (" + c.getEmployer().getName() + ")" : ""))).toList());

		List<Course> courses = new ArrayList<>(courseRepo.findAll());
		courses.sort(CourseComparator.INSTANCE);
		opts.put("courses", courses.stream().limit(25).map(c -> Map.of(
				"id", Objects.requireNonNull(c.getId()),
				"label", c.getTitle() + (c.getSemester() != null ? " (" + c.getSemester() + ")" : ""))).toList());

		List<Book> books = new ArrayList<>(bookRepo.findAll(Sort.by(Sort.Direction.ASC, "title")));
		opts.put("books", books.stream().limit(50).map(b -> Map.of(
				"id", Objects.requireNonNull(b.getId()),
				"label", b.getTitle())).toList());

		List<LearningItem> items = new ArrayList<>(learningItemRepo.findAll(Sort.by(Sort.Direction.ASC, "title")));
		opts.put("learningItems", items.stream().limit(50).map(li -> Map.of(
				"id", Objects.requireNonNull(li.getId()),
				"label", li.getTitle())).toList());

		List<SportType> sportTypes = new ArrayList<>(sportTypeRepo.findAll(Sort.by(Sort.Direction.ASC, "name")));
		opts.put("sportTypes", sportTypes.stream().map(st -> Map.of(
				"id", Objects.requireNonNull(st.getId()),
				"label", st.getName())).toList());

		List<Game> games = new ArrayList<>(gameRepo.findAll(Sort.by(Sort.Direction.ASC, "title")));
		games.sort(Comparator.comparing(Game::getTitle, String.CASE_INSENSITIVE_ORDER));
		opts.put("games", games.stream().limit(50).map(g -> Map.of(
				"id", Objects.requireNonNull(g.getId()),
				"label", g.getTitle())).toList());

		return opts;
	}

	private WorkingContract resolveWorkingContract(@Nullable String contractIdStr) {
		if (contractIdStr != null && !contractIdStr.isBlank()) {
			return workingContractRepo.findById(UUID.fromString(contractIdStr.trim()))
					.orElseThrow(() -> new IllegalArgumentException("Working contract not found: " + contractIdStr));
		}
		return workingContractRepo.findByActiveTrueOrderByStartDateDescTitleAsc().stream()
				.findFirst()
				.orElseThrow(() -> new IllegalStateException(
						"No active working contract found. Create one in /working-contracts first."));
	}

	private static void initRunning(Session s, OffsetDateTime now, @Nullable String comment) {
		s.setStart(now);
		s.setEnd(null);
		s.setPausedAt(null);
		s.setBreakDuration(Duration.ZERO);
		s.setStatus("IN_PROGRESS");
		s.setComment(comment);
	}

	private static ActiveTimerView toActiveView(Session s, OffsetDateTime now) {
		Duration storedBreak = s.getBreakDuration() != null ? s.getBreakDuration() : Duration.ZERO;
		Duration currentPause = (s.getPausedAt() != null && now.isAfter(s.getPausedAt()))
				? Duration.between(s.getPausedAt(), now)
				: Duration.ZERO;
		Duration totalBreak = storedBreak.plus(currentPause);
		Duration gross = now.isAfter(s.getStart()) ? Duration.between(s.getStart(), now) : Duration.ZERO;
		Duration net = gross.minus(totalBreak);
		if (net.isNegative()) {
			net = Duration.ZERO;
		}
		return new ActiveTimerView(
				true,
				s.getId(),
				resolveTypeKey(s),
				resolveDisplayLabel(s),
				s.getStatus(),
				s.isPaused(),
				s.getStart(),
				s.getPausedAt(),
				net.toSeconds(),
				totalBreak.toSeconds(),
				s.getComment());
	}

	private static String resolveTypeKey(Session s) {
		return s.getClass().getSimpleName().replace("Session", "").toUpperCase(Locale.ROOT);
	}

	private static String resolveDisplayLabel(Session s) {
		if (s instanceof CodingSession cs && cs.getProject() != null && !cs.getProject().isBlank()) {
			return "Coding: " + cs.getProject();
		}
		if (s instanceof WorkingSession ws && ws.getWorkingContract() != null) {
			return "Working: " + ws.getWorkingContract().getTitle();
		}
		if (s instanceof LectureSession ls && ls.getCourse() != null) {
			return "Study: " + ls.getCourse().getTitle();
		}
		if (s instanceof ReadingSession rs && rs.getBook() != null) {
			return "Reading: " + rs.getBook().getTitle();
		}
		if (s instanceof LearningSession ls && ls.getLearningItem() != null) {
			return "Learning: " + ls.getLearningItem().getTitle();
		}
		if (s instanceof SportSession ss && ss.getType() != null) {
			return "Sport: " + ss.getType().getName();
		}
		if (s instanceof GamingSession gs && gs.getGame() != null) {
			return "Gaming: " + gs.getGame().getTitle();
		}
		String type = resolveTypeKey(s);
		return type.charAt(0) + type.substring(1).toLowerCase(Locale.ROOT);
	}

	private static @Nullable String trimToNull(@Nullable String v) {
		if (v == null) {
			return null;
		}
		String t = v.trim();
		return t.isEmpty() ? null : t;
	}
}
