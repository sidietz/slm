package de.oberamsystems.slm.mcp;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.converter.StringToOffsetDateTimeConverter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.model.CodingSession;
import de.oberamsystems.slm.model.CodingSessionRepository;
import de.oberamsystems.slm.model.Device;
import de.oberamsystems.slm.model.DeviceRepository;
import de.oberamsystems.slm.model.Employer;
import de.oberamsystems.slm.model.EmployerRepository;
import de.oberamsystems.slm.model.Game;
import de.oberamsystems.slm.model.GameRepository;
import de.oberamsystems.slm.model.GamingSession;
import de.oberamsystems.slm.model.GamingSessionRepository;
import de.oberamsystems.slm.model.LearningItem;
import de.oberamsystems.slm.model.LearningItemRepository;
import de.oberamsystems.slm.model.LearningSession;
import de.oberamsystems.slm.model.LearningSessionRepository;
import de.oberamsystems.slm.model.LectureSession;
import de.oberamsystems.slm.model.MeditationSession;
import de.oberamsystems.slm.model.MeditationSessionRepository;
import de.oberamsystems.slm.model.ReadingSession;
import de.oberamsystems.slm.model.Session;
import de.oberamsystems.slm.model.SessionRepository;
import de.oberamsystems.slm.service.SessionTimerService;
import de.oberamsystems.slm.service.SessionTimerService.ActiveTimerView;
import de.oberamsystems.slm.service.SessionTimerService.StartTimerRequest;
import de.oberamsystems.slm.model.SleepSession;
import de.oberamsystems.slm.model.SleepSessionRepository;
import de.oberamsystems.slm.model.SportSession;
import de.oberamsystems.slm.model.SportSessionRepository;
import de.oberamsystems.slm.model.SportType;
import de.oberamsystems.slm.model.SportTypeRepository;
import de.oberamsystems.slm.model.FreelanceSession;
import de.oberamsystems.slm.model.FreelanceSessionRepository;
import de.oberamsystems.slm.model.SalaryPeriod;
import de.oberamsystems.slm.model.WorkingContract;
import de.oberamsystems.slm.model.WorkingContractRepository;
import de.oberamsystems.slm.model.WorkingSession;
import de.oberamsystems.slm.model.WorkingSessionRepository;
import de.oberamsystems.slm.service.SalaryService;
import de.oberamsystems.slm.service.SalaryService.EmployerBreakdownRow;
import de.oberamsystems.slm.service.SalaryService.SalaryReport;
import de.oberamsystems.slm.service.SalaryService.SalarySessionRow;
import de.oberamsystems.slm.service.WorkingContractService;
import de.oberamsystems.slm.util.SalaryTimeRange;

@Service
public class McpSessionTools {

	@Autowired
	private SessionRepository sessionRepo;

	@Autowired
	private SessionTimerService sessionTimerService;

	@Autowired
	private CodingSessionRepository codingRepo;

	@Autowired
	private SleepSessionRepository sleepRepo;

	@Autowired
	private WorkingSessionRepository workingRepo;

	@Autowired
	private FreelanceSessionRepository freelanceRepo;

	@Autowired
	private WorkingContractRepository workingContractRepo;

	@Autowired
	private WorkingContractService workingContractService;

	@Autowired
	private EmployerRepository employerRepo;

	@Autowired
	private SportSessionRepository sportSessionRepo;

	@Autowired
	private SportTypeRepository sportTypeRepo;

	@Autowired
	private MeditationSessionRepository meditationSessionRepo;

	@Autowired
	private LearningSessionRepository learningSessionRepo;

	@Autowired
	private LearningItemRepository learningItemRepo;

	@Autowired
	private GamingSessionRepository gamingSessionRepo;

	@Autowired
	private GameRepository gameRepo;

	@Autowired
	private DeviceRepository deviceRepo;

	@Autowired
	private SalaryService salaryService;

	@Tool(description = "Calculate daily Four Pillars life balance breakdown (Productivity focus, Sport training, Wellness sleep/meditation, and Leisure gaming)")
	public Map<String, Object> getDailyLifeBalance(
			@ToolParam(description = "Date in format YYYY-MM-DD (e.g. 2026-10-18)") String dateStr) {

		LocalDate date = LocalDate.parse(dateStr);
		OffsetDateTime startOfDay = date.atStartOfDay(TimeZoneConfig.getZoneId()).toOffsetDateTime();
		OffsetDateTime endOfDay = date.plusDays(1).atStartOfDay(TimeZoneConfig.getZoneId()).toOffsetDateTime();

		List<Session> daySessions = sessionRepo.findByStartBetween(startOfDay, endOfDay);

		long productivityMinutes = 0;
		long sportMinutes = 0;
		long wellnessMinutes = 0;
		long leisureMinutes = 0;

		for (Session s : daySessions) {
			Duration d = s.getNetDuration() != null ? s.getNetDuration() : s.getDuration();
			if (d == null && s.getStart() != null && s.getEnd() != null) {
				Duration raw = Duration.between(s.getStart(), s.getEnd());
				Duration brk = s.getBreakDuration() != null ? s.getBreakDuration() : Duration.ZERO;
				d = raw.minus(brk);
			}
			long minutes = (d != null && !d.isNegative()) ? d.toMinutes() : 0;

			if (s instanceof CodingSession || s instanceof WorkingSession || s instanceof FreelanceSession || s instanceof LearningSession || s instanceof ReadingSession || s instanceof LectureSession) {
				productivityMinutes += minutes;
			} else if (s instanceof SportSession) {
				sportMinutes += minutes;
			} else if (s instanceof MeditationSession || s instanceof SleepSession) {
				wellnessMinutes += minutes;
			} else if (s instanceof GamingSession) {
				leisureMinutes += minutes;
			}
		}

		Map<String, Object> balance = new HashMap<>();
		balance.put("date", dateStr);
		balance.put("totalSessionsCount", daySessions.size());
		balance.put("productivityMinutes", productivityMinutes);
		balance.put("productivityHours", String.format("%.2f", productivityMinutes / 60.0));
		balance.put("sportMinutes", sportMinutes);
		balance.put("sportHours", String.format("%.2f", sportMinutes / 60.0));
		balance.put("wellnessMinutes", wellnessMinutes);
		balance.put("wellnessHours", String.format("%.2f", wellnessMinutes / 60.0));
		balance.put("leisureMinutes", leisureMinutes);
		balance.put("leisureHours", String.format("%.2f", leisureMinutes / 60.0));

		return balance;
	}

	@Tool(description = "Retrieve recent time tracking sessions filtered by category (PRODUCTIVITY, SPORT, WELLNESS, LEISURE, or ALL)")
	public List<Map<String, Object>> getRecentSessions(
			@ToolParam(description = "Category: PRODUCTIVITY, SPORT, WELLNESS, LEISURE, or ALL (default ALL)", required = false) String category,
			@ToolParam(description = "Maximum number of sessions to return (default 10)", required = false) Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 10;
		String cat = (category != null && !category.trim().isEmpty()) ? category.trim().toUpperCase(Locale.ROOT) : "ALL";

		List<Session> all = sessionRepo.findAll();
		all.sort(Comparator.comparing(Session::getStart, Comparator.nullsLast(Comparator.reverseOrder())));

		List<Session> filtered = all.stream().filter(s -> {
			if ("ALL".equals(cat)) return true;
			if ("PRODUCTIVITY".equals(cat)) return s instanceof CodingSession || s instanceof WorkingSession || s instanceof FreelanceSession || s instanceof LearningSession || s instanceof ReadingSession || s instanceof LectureSession;
			if ("SPORT".equals(cat)) return s instanceof SportSession;
			if ("WELLNESS".equals(cat)) return s instanceof MeditationSession || s instanceof SleepSession;
			if ("LEISURE".equals(cat)) return s instanceof GamingSession;
			return true;
		}).limit(max).collect(Collectors.toList());

		List<Map<String, Object>> result = new ArrayList<>();
		for (Session s : filtered) {
			Map<String, Object> m = new HashMap<>();
			m.put("id", s.getId());
			m.put("type", getSessionTypeName(s));
			m.put("start", s.getStart() != null ? s.getStart().toString() : null);
			m.put("end", s.getEnd() != null ? s.getEnd().toString() : null);
			Duration net = s.getNetDuration() != null ? s.getNetDuration() : s.getDuration();
			m.put("netDurationMinutes", net != null ? net.toMinutes() : null);
			m.put("focusRating", s.getFocusRating());
			m.put("comment", s.getComment());
			m.put("outcomeSummary", s.getOutcomeSummary());
			result.add(m);
		}

		return result;
	}

	@Tool(description = "Log a completed coding session")
	public Map<String, Object> logCodingSession(
			@ToolParam(description = "Project name (e.g. SLM, Antigravity)") String project,
			@ToolParam(description = "Start datetime in format YYYY-MM-DDTHH:mm (e.g. 2026-10-18T14:00)") String startStr,
			@ToolParam(description = "End datetime in format YYYY-MM-DDTHH:mm (e.g. 2026-10-18T16:30)") String endStr,
			@ToolParam(description = "Break duration in minutes (default 0)", required = false) Integer breakMinutes,
			@ToolParam(description = "Focus rating from 1 to 5", required = false) Integer focusRating,
			@ToolParam(description = "Outcome summary of what was accomplished", required = false) String outcome,
			@ToolParam(description = "Notes or reflection comment", required = false) String comment,
			@ToolParam(description = "Programming language (e.g. Java, TypeScript)", required = false) String language,
			@ToolParam(description = "Git branch", required = false) String branch) {

		OffsetDateTime start = StringToOffsetDateTimeConverter.parse(startStr);
		OffsetDateTime end = StringToOffsetDateTimeConverter.parse(endStr);
		if (start == null) {
			throw new IllegalArgumentException("Invalid start datetime format: " + startStr);
		}
		int bMinutes = (breakMinutes != null && breakMinutes >= 0) ? breakMinutes : 0;

		CodingSession cs = new CodingSession();
		cs.setProject(project);
		cs.setStart(start);
		cs.setEnd(end);
		cs.setBreakDuration(Duration.ofMinutes(bMinutes));
		cs.setFocusRating(focusRating);
		cs.setOutcomeSummary(outcome);
		cs.setComment(comment);
		cs.setLanguage(language);
		cs.setBranch(branch);
		cs.setStatus("COMPLETED");

		cs = codingRepo.save(cs);

		Map<String, Object> res = new HashMap<>();
		res.put("id", cs.getId());
		res.put("project", cs.getProject());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Log a sleep session (bedtime, wake-up time, quality rating, disruptions)")
	public Map<String, Object> logSleepSession(
			@ToolParam(description = "Bedtime in format YYYY-MM-DDTHH:mm (e.g. 2026-10-18T23:30)") String bedtimeStr,
			@ToolParam(description = "Wake-up time in format YYYY-MM-DDTHH:mm (e.g. 2026-10-19T07:15)") String wakeStr,
			@ToolParam(description = "Number of awake disruptions (default 0)", required = false) Integer awakeCount,
			@ToolParam(description = "Awake disruption minutes (default 0)", required = false) Integer breakMinutes,
			@ToolParam(description = "Sleep quality rating from 1 (poor) to 5 (excellent)", required = false) Integer qualityRating,
			@ToolParam(description = "Notes on dreams or restfulness", required = false) String comment) {

		OffsetDateTime start = StringToOffsetDateTimeConverter.parse(bedtimeStr);
		OffsetDateTime end = StringToOffsetDateTimeConverter.parse(wakeStr);
		if (start == null || end == null) {
			throw new IllegalArgumentException("Invalid bedtime or wakeup datetime: " + bedtimeStr + ", " + wakeStr);
		}
		int bMinutes = (breakMinutes != null && breakMinutes >= 0) ? breakMinutes : 0;

		long totalMinutes = Duration.between(start, end).toMinutes();
		long sleepMinutes = Math.max(0, totalMinutes - bMinutes);

		SleepSession ss = new SleepSession();
		ss.setStart(start);
		ss.setEnd(end);
		ss.setBreakDuration(Duration.ofMinutes(bMinutes));
		ss.setLightSleepDuration(Duration.ofMinutes(sleepMinutes));
		ss.setDeepSleepDuration(Duration.ZERO);
		ss.setRemSleepDuration(Duration.ZERO);
		ss.setAwakeCount(awakeCount != null ? awakeCount : 0);
		ss.setFocusRating(qualityRating);
		ss.setComment(comment);
		ss.setStatus("COMPLETED");

		ss = sleepRepo.save(ss);

		Map<String, Object> res = new HashMap<>();
		res.put("id", ss.getId());
		res.put("start", ss.getStart().toString());
		res.put("end", ss.getEnd() != null ? ss.getEnd().toString() : "");
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Retrieve all currently active ongoing sessions (without end time set)")
	public List<Map<String, Object>> getActiveSessions() {
		List<Session> active = sessionRepo.findByEndIsNullOrderByStartDesc();
		List<Map<String, Object>> result = new ArrayList<>();
		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId());

		for (Session s : active) {
			Map<String, Object> map = new HashMap<>();
			map.put("id", String.valueOf(s.getId()));
			map.put("type", getSessionTypeName(s));
			map.put("start", s.getStart() != null ? s.getStart().toString() : null);
			if (s.getStart() != null) {
				map.put("elapsedMinutes", Duration.between(s.getStart(), now).toMinutes());
			}
			map.put("status", s.getStatus());
			if (s instanceof CodingSession cs) {
				map.put("project", cs.getProject());
				map.put("ticket", cs.getTicket());
			} else if (s instanceof WorkingSession ws) {
				map.put("project", ws.getProject());
				map.put("contract", ws.getWorkingContract() != null ? ws.getWorkingContract().getTitle() : null);
			} else if (s instanceof FreelanceSession fs) {
				map.put("project", fs.getProject());
			} else if (s instanceof ReadingSession rs && rs.getBook() != null) {
				map.put("book", rs.getBook().getTitle());
			}
			result.add(map);
		}
		return result;
	}

	@Tool(description = "Start a new ongoing session without an end time (status set to IN_PROGRESS)")
	public Map<String, Object> startSession(
			@ToolParam(description = "Session type: CODING, WORKING, LEARNING, READING, SPORT, MEDITATION, SLEEP, GAMING, LECTURE") String sessionType,
			@ToolParam(description = "Project name, activity description, or title", required = false) String titleOrProject,
			@ToolParam(description = "Optional notes or reflections", required = false) String comment) {

		String type = (sessionType != null ? sessionType.trim().toUpperCase(Locale.ROOT) : "WORKING");
		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId()).truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
		Session s;

		switch (type) {
			case "CODING" -> {
				CodingSession cs = new CodingSession();
				cs.setProject(titleOrProject != null ? titleOrProject : "General Coding");
				s = cs;
			}
			case "FREELANCE" -> {
				FreelanceSession fs = new FreelanceSession();
				fs.setProject(titleOrProject != null ? titleOrProject : "Freelance Work");
				fs.setBillable(true);
				s = fs;
			}
			case "WORKING" -> {
				List<WorkingContract> activeContracts = workingContractService.listActiveContracts();
				if (activeContracts.isEmpty()) {
					FreelanceSession fs = new FreelanceSession();
					fs.setProject(titleOrProject != null ? titleOrProject : "General Work");
					fs.setBillable(true);
					s = fs;
				} else {
					WorkingContract c = activeContracts.get(0);
					UUID cId = c.getId();
					if (cId == null) {
						throw new IllegalStateException("Active working contract has no ID");
					}
					SalaryPeriod sp = workingContractService.resolveSalaryPeriodForDate(cId, now.toLocalDate());
					WorkingSession ws = new WorkingSession();
					ws.setWorkingContract(c);
					ws.setSalaryPeriod(sp);
					ws.setProject(titleOrProject != null ? titleOrProject : c.getTitle());
					s = ws;
				}
			}
			case "LEARNING" -> {
				LearningSession ls = new LearningSession();
				ls.setOutcomeSummary(titleOrProject);
				s = ls;
			}
			case "READING" -> {
				ReadingSession rs = new ReadingSession();
				rs.setStartPageCount(0);
				rs.setEndPageCount(0);
				s = rs;
			}
			case "SPORT" -> {
				SportSession sp = new SportSession();
				sp.setComment(titleOrProject);
				s = sp;
			}
			case "MEDITATION" -> {
				MeditationSession ms = new MeditationSession();
				s = ms;
			}
			case "SLEEP" -> {
				SleepSession sl = new SleepSession();
				sl.setDeepSleepDuration(Duration.ZERO);
				sl.setRemSleepDuration(Duration.ZERO);
				sl.setLightSleepDuration(Duration.ZERO);
				s = sl;
			}
			case "GAMING" -> {
				GamingSession gs = new GamingSession();
				s = gs;
			}
			default -> {
				FreelanceSession fs = new FreelanceSession();
				fs.setProject(titleOrProject != null ? titleOrProject : "General Work");
				fs.setBillable(true);
				s = fs;
			}
		}

		s.setStart(now);
		s.setEnd(null);
		s.setStatus("IN_PROGRESS");
		s.setComment(comment);
		s.setBreakDuration(Duration.ZERO);
		sessionRepo.save(s);

		Map<String, Object> res = new HashMap<>();
		res.put("id", String.valueOf(s.getId()));
		res.put("type", getSessionTypeName(s));
		res.put("start", s.getStart().toString());
		res.put("status", "IN_PROGRESS");
		return res;
	}

	@Tool(description = "Stop an active ongoing session by setting its end time, computing durations, and recording ratings")
	public Map<String, Object> stopSession(
			@ToolParam(description = "Session UUID (optional, if omitted stops the latest active session)", required = false) String sessionId,
			@ToolParam(description = "Break duration in minutes (default 0)", required = false) Integer breakMinutes,
			@ToolParam(description = "Focus/quality rating from 1 to 5", required = false) Integer focusRating,
			@ToolParam(description = "Outcome summary or achievements", required = false) String outcomeSummary,
			@ToolParam(description = "Comments or reflection notes", required = false) String comment) {

		Session session;
		if (sessionId != null && !sessionId.isBlank()) {
			session = sessionRepo.findById(java.util.UUID.fromString(sessionId))
					.orElseThrow(() -> new IllegalArgumentException("Session not found with ID: " + sessionId));
		} else {
			session = sessionRepo.findFirstByEndIsNullOrderByStartDesc()
					.orElseThrow(() -> new IllegalStateException("No active ongoing session found to stop"));
		}

		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId()).truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
		Duration brk = breakMinutes != null ? Duration.ofMinutes(breakMinutes) : Duration.ZERO;
		session.stop(now, brk, focusRating, outcomeSummary, comment);

		if (session instanceof SleepSession ss) {
			Duration net = Duration.between(session.getStart(), now).minus(brk);
			Duration deep = ss.getDeepSleepDuration() != null ? ss.getDeepSleepDuration() : Duration.ZERO;
			Duration rem = ss.getRemSleepDuration() != null ? ss.getRemSleepDuration() : Duration.ZERO;
			Duration light = ss.getLightSleepDuration() != null ? ss.getLightSleepDuration() : Duration.ZERO;
			if (deep.isZero() && rem.isZero() && light.isZero()) {
				ss.setLightSleepDuration(net.isNegative() ? Duration.ZERO : net);
			} else if (light.isZero() && !deep.plus(rem).equals(net)) {
				Duration remaining = net.minus(deep).minus(rem);
				if (!remaining.isNegative()) {
					ss.setLightSleepDuration(remaining);
				}
			}
		}

		sessionRepo.save(session);

		Map<String, Object> res = new HashMap<>();
		res.put("id", String.valueOf(session.getId()));
		res.put("type", getSessionTypeName(session));
		res.put("start", session.getStart().toString());
		res.put("end", session.getEnd() != null ? session.getEnd().toString() : "");
		res.put("status", "COMPLETED");
		return res;
	}

	@Tool(description = "Retrieve recent freelance sessions ordered by most recent first, including client/employer, project, hourly rate, billable flag, task category, and durations")
	public List<Map<String, Object>> getRecentFreelanceSessions(
			@ToolParam(description = "Maximum number of recent freelance sessions to return (default 5)", required = false) @Nullable Integer limit) {
		int max = (limit != null && limit > 0) ? limit : 5;
		return freelanceRepo.findAllByOrderByStartDesc().stream()
				.limit(max)
				.map(fs -> {
					Map<String, Object> map = new LinkedHashMap<>();
					map.put("id", String.valueOf(fs.getId()));
					map.put("start", fs.getStart() != null ? fs.getStart().toString() : null);
					map.put("end", fs.getEnd() != null ? fs.getEnd().toString() : null);
					map.put("durationMinutes", fs.getDuration() != null ? fs.getDuration().toMinutes() : null);
					map.put("breakMinutes", fs.getBreakDuration() != null ? fs.getBreakDuration().toMinutes() : 0L);
					map.put("netDurationMinutes", fs.getNetDuration() != null ? fs.getNetDuration().toMinutes() : null);
					map.put("employerId", fs.getEmployer() != null ? fs.getEmployer().getId() : null);
					map.put("employerName", fs.getEmployer() != null ? fs.getEmployer().getName() : null);
					map.put("project", fs.getProject());
					map.put("hourlyRate", fs.getHourlyRate());
					map.put("billable", fs.getBillable());
					map.put("taskCategory", fs.getTaskCategory());
					map.put("focusRating", fs.getFocusRating());
					map.put("outcomeSummary", fs.getOutcomeSummary());
					map.put("comment", fs.getComment());
					return map;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Retrieve recent employment working sessions ordered by most recent first, including working contract, frozen salary period, project, task category, and durations")
	public List<Map<String, Object>> getRecentWorkingSessions(
			@ToolParam(description = "Maximum number of recent working sessions to return (default 5)", required = false) @Nullable Integer limit) {
		int max = (limit != null && limit > 0) ? limit : 5;
		return workingRepo.findAllByOrderByStartDesc().stream()
				.limit(max)
				.map(ws -> {
					Map<String, Object> map = new LinkedHashMap<>();
					map.put("id", String.valueOf(ws.getId()));
					map.put("start", ws.getStart() != null ? ws.getStart().toString() : null);
					map.put("end", ws.getEnd() != null ? ws.getEnd().toString() : null);
					map.put("durationMinutes", ws.getDuration() != null ? ws.getDuration().toMinutes() : null);
					map.put("breakMinutes", ws.getBreakDuration() != null ? ws.getBreakDuration().toMinutes() : 0L);
					map.put("netDurationMinutes", ws.getNetDuration() != null ? ws.getNetDuration().toMinutes() : null);
					map.put("workingContractId", ws.getWorkingContract() != null ? String.valueOf(ws.getWorkingContract().getId()) : null);
					map.put("workingContractTitle", ws.getWorkingContract() != null ? ws.getWorkingContract().getTitle() : null);
					map.put("employerName", ws.getWorkingContract() != null && ws.getWorkingContract().getEmployer() != null
							? ws.getWorkingContract().getEmployer().getName() : null);
					map.put("salaryPeriodId", ws.getSalaryPeriod() != null ? String.valueOf(ws.getSalaryPeriod().getId()) : null);
					map.put("hourlyRate", ws.getSalaryPeriod() != null ? ws.getSalaryPeriod().getHourlyRate() : null);
					map.put("project", ws.getProject());
					map.put("taskCategory", ws.getTaskCategory());
					map.put("focusRating", ws.getFocusRating());
					map.put("outcomeSummary", ws.getOutcomeSummary());
					map.put("comment", ws.getComment());
					return map;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "List all registered employers/clients sorted alphabetically by name")
	public List<Map<String, Object>> listEmployers() {
		return employerRepo.findAll().stream()
				.sorted(Comparator.comparing(Employer::getName, String.CASE_INSENSITIVE_ORDER))
				.map(emp -> {
					Map<String, Object> map = new LinkedHashMap<>();
					map.put("id", emp.getId());
					map.put("name", emp.getName());
					return map;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Log a freelance session. If employer/client, project, hourlyRate, billable, or taskCategory are omitted and inheritFromLast is true (default), they are automatically inherited from the most recently recorded freelance session.")
	public Map<String, Object> logFreelanceSession(
			@ToolParam(description = "Start time in format YYYY-MM-DDTHH:mm (e.g. 2026-12-11T08:15)") String startStr,
			@ToolParam(description = "End time in format YYYY-MM-DDTHH:mm (e.g. 2026-12-11T16:45)", required = false) @Nullable String endStr,
			@ToolParam(description = "Project name (optional; inherits from last freelance session if omitted)", required = false) @Nullable String project,
			@ToolParam(description = "Employer/client ID (optional; inherits from last freelance session if omitted)", required = false) @Nullable Long employerId,
			@ToolParam(description = "Employer/client name (optional; matched case-insensitively against registered employers)", required = false) @Nullable String employerName,
			@ToolParam(description = "Hourly rate in EUR (optional; inherits from last freelance session if omitted)", required = false) @Nullable BigDecimal hourlyRate,
			@ToolParam(description = "Whether the freelance session is billable (optional; inherits from last freelance session if omitted)", required = false) @Nullable Boolean billable,
			@ToolParam(description = "Task category (optional; inherits from last freelance session if omitted)", required = false) @Nullable String taskCategory,
			@ToolParam(description = "Break duration in minutes (default 0)", required = false) @Nullable Integer breakMinutes,
			@ToolParam(description = "Focus rating from 1 to 5", required = false) @Nullable Integer focusRating,
			@ToolParam(description = "Outcome summary of what was accomplished", required = false) @Nullable String outcome,
			@ToolParam(description = "Notes or reflection comment", required = false) @Nullable String comment,
			@ToolParam(description = "Inherit omitted fields from the most recent freelance session (default true)", required = false) @Nullable Boolean inheritFromLast) {

		OffsetDateTime start = StringToOffsetDateTimeConverter.parse(startStr);
		OffsetDateTime end = (endStr != null && !endStr.isBlank()) ? StringToOffsetDateTimeConverter.parse(endStr) : null;
		if (start == null) {
			throw new IllegalArgumentException("Invalid start datetime format: " + startStr);
		}
		if (endStr != null && !endStr.isBlank() && end == null) {
			throw new IllegalArgumentException("Invalid end datetime format: " + endStr);
		}
		int bMinutes = (breakMinutes != null && breakMinutes >= 0) ? breakMinutes : 0;

		boolean shouldInherit = inheritFromLast == null || inheritFromLast;
		Optional<FreelanceSession> lastOpt = shouldInherit ? freelanceRepo.findFirstByOrderByStartDesc() : Optional.empty();
		List<String> inheritedFields = new ArrayList<>();

		Employer resolvedEmployer = null;
		if (employerId != null) {
			resolvedEmployer = employerRepo.findById(employerId)
					.orElseThrow(() -> new IllegalArgumentException("Employer not found with ID: " + employerId));
		} else if (employerName != null && !employerName.isBlank()) {
			String needle = employerName.trim();
			resolvedEmployer = employerRepo.findAll().stream()
					.filter(e -> e.getName().equalsIgnoreCase(needle))
					.findFirst()
					.or(() -> employerRepo.findAll().stream()
							.filter(e -> e.getName().toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT)))
							.findFirst())
					.orElseThrow(() -> new IllegalArgumentException("Employer not found with name: " + employerName));
		} else if (lastOpt.isPresent() && lastOpt.get().getEmployer() != null) {
			resolvedEmployer = lastOpt.get().getEmployer();
			inheritedFields.add("employer");
		}

		String resolvedProject = project;
		if ((resolvedProject == null || resolvedProject.isBlank()) && lastOpt.isPresent() && lastOpt.get().getProject() != null) {
			resolvedProject = lastOpt.get().getProject();
			inheritedFields.add("project");
		}

		BigDecimal resolvedHourlyRate = hourlyRate;
		if (resolvedHourlyRate == null && lastOpt.isPresent() && lastOpt.get().getHourlyRate() != null) {
			resolvedHourlyRate = lastOpt.get().getHourlyRate();
			inheritedFields.add("hourlyRate");
		}

		Boolean resolvedBillable = billable;
		if (resolvedBillable == null) {
			if (lastOpt.isPresent() && lastOpt.get().getBillable() != null) {
				resolvedBillable = lastOpt.get().getBillable();
				inheritedFields.add("billable");
			} else {
				resolvedBillable = Boolean.TRUE;
			}
		}

		String resolvedTaskCategory = taskCategory;
		if ((resolvedTaskCategory == null || resolvedTaskCategory.isBlank()) && lastOpt.isPresent() && lastOpt.get().getTaskCategory() != null) {
			resolvedTaskCategory = lastOpt.get().getTaskCategory();
			inheritedFields.add("taskCategory");
		}

		FreelanceSession fs = new FreelanceSession();
		fs.setEmployer(resolvedEmployer);
		fs.setProject(resolvedProject);
		fs.setHourlyRate(resolvedHourlyRate);
		fs.setBillable(resolvedBillable);
		fs.setTaskCategory(resolvedTaskCategory);
		fs.setStart(start);
		fs.setEnd(end);
		fs.setBreakDuration(Duration.ofMinutes(bMinutes));
		fs.setFocusRating(focusRating);
		fs.setOutcomeSummary(outcome);
		fs.setComment(comment);
		fs.setStatus(end != null ? "COMPLETED" : "IN_PROGRESS");

		fs = freelanceRepo.save(fs);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", String.valueOf(fs.getId()));
		res.put("status", "SUCCESS");
		res.put("sessionStatus", fs.getStatus());
		res.put("start", fs.getStart().toString());
		res.put("end", fs.getEnd() != null ? fs.getEnd().toString() : null);
		res.put("breakMinutes", bMinutes);
		if (fs.getEnd() != null) {
			long totalMinutes = Duration.between(fs.getStart(), fs.getEnd()).toMinutes();
			res.put("durationMinutes", totalMinutes);
			res.put("netDurationMinutes", Math.max(0L, totalMinutes - bMinutes));
		}
		res.put("employerId", fs.getEmployer() != null ? fs.getEmployer().getId() : null);
		res.put("employerName", fs.getEmployer() != null ? fs.getEmployer().getName() : null);
		res.put("project", fs.getProject());
		res.put("hourlyRate", fs.getHourlyRate());
		res.put("billable", fs.getBillable());
		res.put("taskCategory", fs.getTaskCategory());
		res.put("inheritedFields", inheritedFields);
		return res;
	}

	@Tool(description = "Log an employment working session against an active WorkingContract (use listWorkingContracts to look up contract IDs). Automatically resolves and freezes the SalaryPeriod valid on the session start date.")
	public Map<String, Object> logWorkingSession(
			@ToolParam(description = "Working contract UUID (optional; inherits from last working session or first active contract if omitted)", required = false) @Nullable String workingContractId,
			@ToolParam(description = "Start time in format YYYY-MM-DDTHH:mm (e.g. 2026-12-21T09:00)") String startStr,
			@ToolParam(description = "End time in format YYYY-MM-DDTHH:mm (e.g. 2026-12-21T13:30)", required = false) @Nullable String endStr,
			@ToolParam(description = "Optional project or focus area", required = false) @Nullable String project,
			@ToolParam(description = "Optional task category", required = false) @Nullable String taskCategory,
			@ToolParam(description = "Break duration in minutes (default 0)", required = false) @Nullable Integer breakMinutes,
			@ToolParam(description = "Focus rating from 1 to 5", required = false) @Nullable Integer focusRating,
			@ToolParam(description = "Outcome summary", required = false) @Nullable String outcome,
			@ToolParam(description = "Notes or comment", required = false) @Nullable String comment) {

		OffsetDateTime start = StringToOffsetDateTimeConverter.parse(startStr);
		OffsetDateTime end = (endStr != null && !endStr.isBlank()) ? StringToOffsetDateTimeConverter.parse(endStr) : null;
		if (start == null) {
			throw new IllegalArgumentException("Invalid start datetime format: " + startStr);
		}
		if (endStr != null && !endStr.isBlank() && end == null) {
			throw new IllegalArgumentException("Invalid end datetime format: " + endStr);
		}
		int bMinutes = (breakMinutes != null && breakMinutes >= 0) ? breakMinutes : 0;

		WorkingContract contract;
		if (workingContractId != null && !workingContractId.isBlank()) {
			UUID cId = UUID.fromString(workingContractId.trim());
			contract = workingContractRepo.findById(cId)
					.orElseThrow(() -> new IllegalArgumentException("Working contract not found: " + cId));
		} else {
			Optional<WorkingSession> lastOpt = workingRepo.findFirstByOrderByStartDesc();
			if (lastOpt.isPresent() && lastOpt.get().getWorkingContract() != null) {
				contract = lastOpt.get().getWorkingContract();
			} else {
				List<WorkingContract> active = workingContractService.listActiveContracts();
				if (active.isEmpty()) {
					throw new IllegalArgumentException("No active working contract found. Create one first or use logFreelanceSession.");
				}
				contract = active.get(0);
			}
		}

		UUID resolvedContractId = contract.getId();
		if (resolvedContractId == null) {
			throw new IllegalStateException("Working contract has no ID");
		}
		LocalDate sessionDate = start.atZoneSameInstant(TimeZoneConfig.getZoneId()).toLocalDate();
		SalaryPeriod salaryPeriod = workingContractService.resolveSalaryPeriodForDate(resolvedContractId, sessionDate);

		WorkingSession ws = new WorkingSession();
		ws.setWorkingContract(contract);
		ws.setSalaryPeriod(salaryPeriod);
		ws.setProject(project);
		ws.setTaskCategory(taskCategory);
		ws.setStart(start);
		ws.setEnd(end);
		ws.setBreakDuration(Duration.ofMinutes(bMinutes));
		ws.setFocusRating(focusRating);
		ws.setOutcomeSummary(outcome);
		ws.setComment(comment);
		ws.setStatus(end != null ? "COMPLETED" : "IN_PROGRESS");
		ws = workingRepo.save(ws);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", String.valueOf(ws.getId()));
		res.put("status", "SUCCESS");
		res.put("workingContractId", String.valueOf(resolvedContractId));
		res.put("workingContractTitle", contract.getTitle());
		res.put("salaryPeriodId", String.valueOf(salaryPeriod.getId()));
		res.put("payType", salaryPeriod.getPayType().name());
		res.put("hourlyRate", salaryPeriod.getHourlyRate());
		res.put("start", ws.getStart().toString());
		res.put("end", ws.getEnd() != null ? ws.getEnd().toString() : null);
		res.put("breakMinutes", bMinutes);
		return res;
	}

	@Tool(description = "Create a new employer/client for tracking working sessions")
	public Map<String, Object> createEmployer(
			@ToolParam(description = "Employer or client name") String name) {
		Employer emp = employerRepo.save(new Employer(name.trim()));
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", emp.getId());
		res.put("name", emp.getName());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "List all registered sport types sorted alphabetically by name")
	public List<Map<String, Object>> listSportTypes() {
		return sportTypeRepo.findAll().stream()
				.sorted(Comparator.comparing(SportType::getName, String.CASE_INSENSITIVE_ORDER))
				.map(st -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", st.getId());
					m.put("name", st.getName());
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Log a completed sport/workout session (Sport pillar)")
	public Map<String, Object> logSportSession(
			@ToolParam(description = "Start time in format YYYY-MM-DDTHH:mm") String startStr,
			@ToolParam(description = "End time in format YYYY-MM-DDTHH:mm") String endStr,
			@ToolParam(description = "SportType ID (use listSportTypes to look up)", required = false) @Nullable Long sportTypeId,
			@ToolParam(description = "SportType name (matched case-insensitively if sportTypeId is omitted)", required = false) @Nullable String sportTypeName,
			@ToolParam(description = "Break duration in minutes (default 0)", required = false) @Nullable Integer breakMinutes,
			@ToolParam(description = "Focus/effort rating from 1 to 5", required = false) @Nullable Integer focusRating,
			@ToolParam(description = "Outcome summary", required = false) @Nullable String outcome,
			@ToolParam(description = "Notes or reflection comment", required = false) @Nullable String comment) {

		OffsetDateTime start = StringToOffsetDateTimeConverter.parse(startStr);
		OffsetDateTime end = StringToOffsetDateTimeConverter.parse(endStr);
		if (start == null || end == null) {
			throw new IllegalArgumentException("Invalid start or end datetime: " + startStr + ", " + endStr);
		}
		SportType sportType = resolveSportType(sportTypeId, sportTypeName);
		int bMinutes = (breakMinutes != null && breakMinutes >= 0) ? breakMinutes : 0;

		SportSession ss = new SportSession();
		if (sportType != null) {
			ss.setType(sportType);
		}
		ss.setStart(start);
		ss.setEnd(end);
		ss.setBreakDuration(Duration.ofMinutes(bMinutes));
		ss.setFocusRating(focusRating);
		ss.setOutcomeSummary(outcome);
		ss.setComment(comment);
		ss.setStatus("COMPLETED");
		ss = sportSessionRepo.save(ss);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", String.valueOf(ss.getId()));
		res.put("sportType", sportType != null ? sportType.getName() : null);
		res.put("start", ss.getStart().toString());
		res.put("end", ss.getEnd() != null ? ss.getEnd().toString() : null);
		res.put("durationMinutes", Duration.between(start, end).toMinutes());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Log a completed meditation session (Wellness pillar)")
	public Map<String, Object> logMeditationSession(
			@ToolParam(description = "Start time in format YYYY-MM-DDTHH:mm") String startStr,
			@ToolParam(description = "End time in format YYYY-MM-DDTHH:mm") String endStr,
			@ToolParam(description = "Break duration in minutes (default 0)", required = false) @Nullable Integer breakMinutes,
			@ToolParam(description = "Calmness/focus rating from 1 to 5", required = false) @Nullable Integer focusRating,
			@ToolParam(description = "Outcome summary", required = false) @Nullable String outcome,
			@ToolParam(description = "Notes or reflection comment", required = false) @Nullable String comment) {

		OffsetDateTime start = StringToOffsetDateTimeConverter.parse(startStr);
		OffsetDateTime end = StringToOffsetDateTimeConverter.parse(endStr);
		if (start == null || end == null) {
			throw new IllegalArgumentException("Invalid start or end datetime: " + startStr + ", " + endStr);
		}
		int bMinutes = (breakMinutes != null && breakMinutes >= 0) ? breakMinutes : 0;

		MeditationSession ms = new MeditationSession();
		ms.setStart(start);
		ms.setEnd(end);
		ms.setBreakDuration(Duration.ofMinutes(bMinutes));
		ms.setFocusRating(focusRating);
		ms.setOutcomeSummary(outcome);
		ms.setComment(comment);
		ms.setStatus("COMPLETED");
		ms = meditationSessionRepo.save(ms);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", String.valueOf(ms.getId()));
		res.put("start", ms.getStart().toString());
		res.put("end", ms.getEnd() != null ? ms.getEnd().toString() : null);
		res.put("durationMinutes", Duration.between(start, end).toMinutes());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "List all learning items sorted alphabetically by title")
	public List<Map<String, Object>> listLearningItems() {
		return learningItemRepo.findAll().stream()
				.sorted(Comparator.comparing(LearningItem::getTitle, String.CASE_INSENSITIVE_ORDER))
				.map(item -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", item.getId());
					m.put("title", item.getTitle());
					m.put("author", item.getAuthor());
					m.put("source", item.getSource() != null ? item.getSource().name() : null);
					m.put("status", item.getStatus() != null ? item.getStatus().name() : null);
					m.put("progress", item.getProgress());
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Log a completed learning session (Productivity pillar)")
	public Map<String, Object> logLearningSession(
			@ToolParam(description = "Start time in format YYYY-MM-DDTHH:mm") String startStr,
			@ToolParam(description = "End time in format YYYY-MM-DDTHH:mm") String endStr,
			@ToolParam(description = "Optional LearningItem ID (use listLearningItems to look up)", required = false) @Nullable Long learningItemId,
			@ToolParam(description = "Optional units/chapters completed", required = false) @Nullable Integer unitsCompleted,
			@ToolParam(description = "Break duration in minutes (default 0)", required = false) @Nullable Integer breakMinutes,
			@ToolParam(description = "Focus rating from 1 to 5", required = false) @Nullable Integer focusRating,
			@ToolParam(description = "Outcome summary", required = false) @Nullable String outcome,
			@ToolParam(description = "Notes or reflection comment", required = false) @Nullable String comment) {

		OffsetDateTime start = StringToOffsetDateTimeConverter.parse(startStr);
		OffsetDateTime end = StringToOffsetDateTimeConverter.parse(endStr);
		if (start == null || end == null) {
			throw new IllegalArgumentException("Invalid start or end datetime: " + startStr + ", " + endStr);
		}
		int bMinutes = (breakMinutes != null && breakMinutes >= 0) ? breakMinutes : 0;

		LearningSession ls = new LearningSession();
		LearningItem item = null;
		if (learningItemId != null) {
			item = learningItemRepo.findById(learningItemId)
					.orElseThrow(() -> new IllegalArgumentException("LearningItem not found with ID: " + learningItemId));
			ls.setLearningItem(item);
		}
		if (unitsCompleted != null) {
			ls.setUnitsCompleted(unitsCompleted);
		}
		ls.setStart(start);
		ls.setEnd(end);
		ls.setBreakDuration(Duration.ofMinutes(bMinutes));
		ls.setFocusRating(focusRating);
		ls.setOutcomeSummary(outcome);
		ls.setComment(comment);
		ls.setStatus("COMPLETED");
		ls = learningSessionRepo.save(ls);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", String.valueOf(ls.getId()));
		res.put("learningItem", item != null ? item.getTitle() : null);
		res.put("unitsCompleted", unitsCompleted);
		res.put("start", ls.getStart().toString());
		res.put("end", ls.getEnd() != null ? ls.getEnd().toString() : null);
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "List all registered games sorted alphabetically by title")
	public List<Map<String, Object>> listGames() {
		return gameRepo.findAll().stream()
				.sorted(Comparator.comparing(Game::getTitle, String.CASE_INSENSITIVE_ORDER))
				.map(g -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", g.getId());
					m.put("title", g.getTitle());
					m.put("series", g.getSeries());
					m.put("lastPlayed", g.getLastPlayed() != null ? g.getLastPlayed().toString() : null);
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "List all registered devices sorted alphabetically by name")
	public List<Map<String, Object>> listDevices() {
		return deviceRepo.findAll().stream()
				.sorted(Comparator.comparing(Device::getName, String.CASE_INSENSITIVE_ORDER))
				.map(d -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", d.getId());
					m.put("name", d.getName());
					m.put("modelName", d.getModelName());
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Log a completed gaming session (Leisure pillar)")
	public Map<String, Object> logGamingSession(
			@ToolParam(description = "Start time in format YYYY-MM-DDTHH:mm") String startStr,
			@ToolParam(description = "End time in format YYYY-MM-DDTHH:mm") String endStr,
			@ToolParam(description = "Game ID (use listGames to look up)", required = false) @Nullable Long gameId,
			@ToolParam(description = "Game title (matched case-insensitively if gameId is omitted)", required = false) @Nullable String gameTitle,
			@ToolParam(description = "Optional Device ID (use listDevices to look up)", required = false) @Nullable Long deviceId,
			@ToolParam(description = "Optional game mode (e.g. Solo, Co-op, Multiplayer)", required = false) @Nullable String gameMode,
			@ToolParam(description = "Break duration in minutes (default 0)", required = false) @Nullable Integer breakMinutes,
			@ToolParam(description = "Enjoyment/focus rating from 1 to 5", required = false) @Nullable Integer focusRating,
			@ToolParam(description = "Outcome summary", required = false) @Nullable String outcome,
			@ToolParam(description = "Notes or reflection comment", required = false) @Nullable String comment) {

		OffsetDateTime start = StringToOffsetDateTimeConverter.parse(startStr);
		OffsetDateTime end = StringToOffsetDateTimeConverter.parse(endStr);
		if (start == null || end == null) {
			throw new IllegalArgumentException("Invalid start or end datetime: " + startStr + ", " + endStr);
		}
		int bMinutes = (breakMinutes != null && breakMinutes >= 0) ? breakMinutes : 0;

		GamingSession gs = new GamingSession();
		Game game = resolveGame(gameId, gameTitle);
		if (game != null) {
			gs.setGame(game);
		}
		Device device = null;
		if (deviceId != null) {
			device = deviceRepo.findById(deviceId)
					.orElseThrow(() -> new IllegalArgumentException("Device not found with ID: " + deviceId));
			gs.setDevice(device);
		}
		if (gameMode != null && !gameMode.isBlank()) {
			gs.setGameMode(gameMode.trim());
		}
		gs.setStart(start);
		gs.setEnd(end);
		gs.setBreakDuration(Duration.ofMinutes(bMinutes));
		gs.setFocusRating(focusRating);
		gs.setOutcomeSummary(outcome);
		gs.setComment(comment);
		gs.setStatus("COMPLETED");
		gs = gamingSessionRepo.save(gs);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", String.valueOf(gs.getId()));
		res.put("game", game != null ? game.getTitle() : null);
		res.put("device", device != null ? device.getName() : null);
		res.put("gameMode", gameMode);
		res.put("start", gs.getStart().toString());
		res.put("end", gs.getEnd() != null ? gs.getEnd().toString() : null);
		res.put("status", "SUCCESS");
		return res;
	}

	private @Nullable SportType resolveSportType(@Nullable Long sportTypeId, @Nullable String sportTypeName) {
		if (sportTypeId != null) {
			return sportTypeRepo.findById(sportTypeId)
					.orElseThrow(() -> new IllegalArgumentException("SportType not found with ID: " + sportTypeId));
		}
		if (sportTypeName != null && !sportTypeName.isBlank()) {
			String needle = sportTypeName.trim();
			return sportTypeRepo.findAll().stream()
					.filter(st -> st.getName().equalsIgnoreCase(needle))
					.findFirst()
					.or(() -> sportTypeRepo.findAll().stream()
							.filter(st -> st.getName().toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT)))
							.findFirst())
					.orElseThrow(() -> new IllegalArgumentException("SportType not found with name: " + sportTypeName));
		}
		return null;
	}

	private @Nullable Game resolveGame(@Nullable Long gameId, @Nullable String gameTitle) {
		if (gameId != null) {
			return gameRepo.findById(gameId)
					.orElseThrow(() -> new IllegalArgumentException("Game not found with ID: " + gameId));
		}
		if (gameTitle != null && !gameTitle.isBlank()) {
			String needle = gameTitle.trim();
			return gameRepo.findAll().stream()
					.filter(g -> g.getTitle().equalsIgnoreCase(needle))
					.findFirst()
					.or(() -> gameRepo.findAll().stream()
							.filter(g -> g.getTitle().toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT)))
							.findFirst())
					.orElseThrow(() -> new IllegalArgumentException("Game not found with title: " + gameTitle));
		}
		return null;
	}

	@Tool(description = "Calculate employment salary earnings (working sessions + fixed monthly salaries + special payments) for a duration range (THIS_MONTH, LAST_MONTH, THIS_QUARTER, LAST_QUARTER, THIS_YEAR, LAST_YEAR, TOTAL), optionally filtered by employerId (use listEmployers to look up)")
	public Map<String, Object> getSalarySummary(
			@ToolParam(description = "Duration range: THIS_MONTH (default), LAST_MONTH, THIS_QUARTER, LAST_QUARTER, THIS_YEAR, LAST_YEAR, or TOTAL", required = false) @Nullable String range,
			@ToolParam(description = "Optional Employer ID to filter by (use listEmployers to look up)", required = false) @Nullable Long employerId) {

		SalaryTimeRange timeRange = SalaryTimeRange.fromParam(range);
		SalaryReport report = salaryService.calculateSalary(timeRange, employerId);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("range", report.range().name());
		res.put("window", report.windowLabel());
		res.put("totalEarningsEur", report.totalEarnings());
		res.put("regularHourlyEarningsEur", report.regularEarnings());
		res.put("fixedMonthlyEarningsEur", report.fixedSalaryEarnings());
		res.put("specialPaymentEarningsEur", report.specialPaymentEarnings());
		res.put("totalBillableHours", report.totalBillableHours());
		res.put("formattedBillableDuration", report.formattedBillableDuration());
		res.put("effectiveAverageRateEur", report.effectiveAverageRate());
		res.put("sessionCount", report.sessionCount());
		res.put("specialPaymentCount", report.specialPaymentCount());

		List<Map<String, Object>> breakdownList = new ArrayList<>();
		for (EmployerBreakdownRow emp : report.employerBreakdown()) {
			Map<String, Object> em = new LinkedHashMap<>();
			em.put("employerId", emp.employerId());
			em.put("employerName", emp.employerName());
			em.put("sessionCount", emp.sessionCount());
			em.put("totalHours", emp.totalHours());
			em.put("totalEarningsEur", emp.totalEarnings());
			em.put("sharePercent", emp.sharePercent());
			breakdownList.add(em);
		}
		res.put("employerBreakdown", breakdownList);

		List<Map<String, Object>> sessionList = new ArrayList<>();
		for (SalarySessionRow row : report.sessions()) {
			Map<String, Object> sm = new LinkedHashMap<>();
			sm.put("id", row.id() != null ? row.id().toString() : null);
			sm.put("start", row.start().toString());
			sm.put("end", row.end() != null ? row.end().toString() : null);
			sm.put("contractTitle", row.contractTitle());
			sm.put("employerName", row.employerName());
			sm.put("project", row.project());
			sm.put("taskCategory", row.taskCategory());
			sm.put("netHours", row.netHours());
			sm.put("hourlyRateEur", row.hourlyRate());
			sm.put("earningsEur", row.earnings());
			sessionList.add(sm);
		}
		res.put("sessions", sessionList);
		return res;
	}

	@Tool(description = "Get the currently running or paused global live session timer (stopwatch), including net elapsed seconds and break seconds")
	public Map<String, Object> getActiveSessionTimer() {
		return toTimerMap(sessionTimerService.getActiveTimer());
	}

	@Tool(description = "Start a live session timer (stopwatch) for CODING, WORKING, LECTURE, LEARNING, READING, MEDITATION, SPORT, or GAMING")
	public Map<String, Object> startSessionTimer(
			@ToolParam(description = "Session type: CODING, WORKING, LECTURE, LEARNING, READING, MEDITATION, SPORT, or GAMING") String sessionType,
			@ToolParam(description = "Optional project name or topic", required = false) @Nullable String project,
			@ToolParam(description = "Optional comment or description", required = false) @Nullable String comment,
			@ToolParam(description = "Optional courseId for LECTURE sessions", required = false) @Nullable Long courseId,
			@ToolParam(description = "Optional workingContractId UUID for WORKING sessions (defaults to active contract)", required = false) @Nullable String workingContractId,
			@ToolParam(description = "Optional bookId for READING sessions", required = false) @Nullable Long bookId) {
		ActiveTimerView view = sessionTimerService.startTimer(new StartTimerRequest(
				sessionType, comment, project, courseId, workingContractId, null, bookId, null, null, null));
		Map<String, Object> res = toTimerMap(view);
		res.put("statusResult", "STARTED");
		return res;
	}

	@Tool(description = "Pause the currently active live session timer (accumulates pause time into breakDuration upon resume or stop)")
	public Map<String, Object> pauseSessionTimer(
			@ToolParam(description = "Optional session UUID (defaults to currently active session)", required = false) @Nullable String sessionId) {
		UUID id = resolveActiveTimerId(sessionId);
		Map<String, Object> res = toTimerMap(sessionTimerService.pauseTimer(id));
		res.put("statusResult", "PAUSED");
		return res;
	}

	@Tool(description = "Resume a paused live session timer, adding elapsed pause duration into breakDuration")
	public Map<String, Object> resumeSessionTimer(
			@ToolParam(description = "Optional session UUID (defaults to currently active session)", required = false) @Nullable String sessionId) {
		UUID id = resolveActiveTimerId(sessionId);
		Map<String, Object> res = toTimerMap(sessionTimerService.resumeTimer(id));
		res.put("statusResult", "RESUMED");
		return res;
	}

	@Tool(description = "Stop and complete the currently active or paused live session timer with optional focus rating (1-5) and summary")
	public Map<String, Object> stopSessionTimer(
			@ToolParam(description = "Optional session UUID (defaults to currently active session)", required = false) @Nullable String sessionId,
			@ToolParam(description = "Optional focus / quality rating 1..5", required = false) @Nullable Integer focusRating,
			@ToolParam(description = "Optional outcome summary or note", required = false) @Nullable String outcomeSummary) {
		UUID id = resolveActiveTimerId(sessionId);
		Map<String, Object> res = sessionTimerService.stopTimer(id, focusRating, outcomeSummary, outcomeSummary);
		res.put("statusResult", "COMPLETED");
		return res;
	}

	private UUID resolveActiveTimerId(@Nullable String sessionId) {
		if (sessionId != null && !sessionId.isBlank()) {
			return UUID.fromString(sessionId.trim());
		}
		ActiveTimerView active = sessionTimerService.getActiveTimer();
		if (!active.active() || active.sessionId() == null) {
			throw new IllegalStateException("No active live session timer is currently running.");
		}
		return active.sessionId();
	}

	private static Map<String, Object> toTimerMap(ActiveTimerView v) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("active", v.active());
		m.put("sessionId", v.sessionId() != null ? v.sessionId().toString() : null);
		m.put("sessionType", v.sessionType());
		m.put("label", v.label());
		m.put("status", v.status());
		m.put("paused", v.paused());
		m.put("startTime", v.startTime() != null ? v.startTime().toString() : null);
		m.put("pausedAt", v.pausedAt() != null ? v.pausedAt().toString() : null);
		m.put("elapsedNetSeconds", v.elapsedNetSeconds());
		m.put("breakSeconds", v.breakSeconds());
		m.put("comment", v.comment());
		return m;
	}

	private String getSessionTypeName(Session s) {
		if (s instanceof CodingSession) return "CODING";
		if (s instanceof WorkingSession) return "WORKING";
		if (s instanceof FreelanceSession) return "FREELANCE";
		if (s instanceof LearningSession) return "LEARNING";
		if (s instanceof ReadingSession) return "READING";
		if (s instanceof SportSession) return "SPORT";
		if (s instanceof LectureSession) return "LECTURE";
		if (s instanceof MeditationSession) return "MEDITATION";
		if (s instanceof SleepSession) return "SLEEP";
		if (s instanceof GamingSession) return "GAMING";
		return "OTHER";
	}
}
