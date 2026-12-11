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
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.model.CodingSession;
import de.oberamsystems.slm.model.CodingSessionRepository;
import de.oberamsystems.slm.model.Employer;
import de.oberamsystems.slm.model.EmployerRepository;
import de.oberamsystems.slm.model.GamingSession;
import de.oberamsystems.slm.model.LearningSession;
import de.oberamsystems.slm.model.LectureSession;
import de.oberamsystems.slm.model.MeditationSession;
import de.oberamsystems.slm.model.ReadingSession;
import de.oberamsystems.slm.model.Session;
import de.oberamsystems.slm.model.SessionRepository;
import de.oberamsystems.slm.model.SleepSession;
import de.oberamsystems.slm.model.SleepSessionRepository;
import de.oberamsystems.slm.model.SportSession;
import de.oberamsystems.slm.model.WorkingSession;
import de.oberamsystems.slm.model.WorkingSessionRepository;

@Service
public class McpSessionTools {

	@Autowired
	private SessionRepository sessionRepo;

	@Autowired
	private CodingSessionRepository codingRepo;

	@Autowired
	private SleepSessionRepository sleepRepo;

	@Autowired
	private WorkingSessionRepository workingRepo;

	@Autowired
	private EmployerRepository employerRepo;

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

			if (s instanceof CodingSession || s instanceof WorkingSession || s instanceof LearningSession || s instanceof ReadingSession || s instanceof LectureSession) {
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
		String cat = (category != null && !category.trim().isEmpty()) ? category.trim().toUpperCase() : "ALL";

		List<Session> all = sessionRepo.findAll();
		all.sort(Comparator.comparing(Session::getStart, Comparator.nullsLast(Comparator.reverseOrder())));

		List<Session> filtered = all.stream().filter(s -> {
			if ("ALL".equals(cat)) return true;
			if ("PRODUCTIVITY".equals(cat)) return s instanceof CodingSession || s instanceof WorkingSession || s instanceof LearningSession || s instanceof ReadingSession || s instanceof LectureSession;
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

		String type = (sessionType != null ? sessionType.trim().toUpperCase() : "WORKING");
		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId()).truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
		Session s;

		switch (type) {
			case "CODING" -> {
				CodingSession cs = new CodingSession();
				cs.setProject(titleOrProject != null ? titleOrProject : "General Coding");
				s = cs;
			}
			case "WORKING" -> {
				WorkingSession ws = new WorkingSession();
				ws.setProject(titleOrProject != null ? titleOrProject : "General Work");
				ws.setBillable(true);
				s = ws;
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
				WorkingSession ws = new WorkingSession();
				ws.setProject(titleOrProject != null ? titleOrProject : "General Work");
				s = ws;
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

	@Tool(description = "Retrieve recent working sessions ordered by most recent first, including client/employer, project, hourly rate, billable flag, task category, and durations")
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
					map.put("employerId", ws.getEmployer() != null ? ws.getEmployer().getId() : null);
					map.put("employerName", ws.getEmployer() != null ? ws.getEmployer().getName() : null);
					map.put("project", ws.getProject());
					map.put("hourlyRate", ws.getHourlyRate());
					map.put("billable", ws.getBillable());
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

	@Tool(description = "Log a working session. If employer/client, project, hourlyRate, billable, or taskCategory are omitted and inheritFromLast is true (default), they are automatically inherited from the most recently recorded working session.")
	public Map<String, Object> logWorkingSession(
			@ToolParam(description = "Start time in format YYYY-MM-DDTHH:mm (e.g. 2026-12-11T08:15)") String startStr,
			@ToolParam(description = "End time in format YYYY-MM-DDTHH:mm (e.g. 2026-12-11T16:45)", required = false) @Nullable String endStr,
			@ToolParam(description = "Project name (optional; inherits from last working session if omitted)", required = false) @Nullable String project,
			@ToolParam(description = "Employer/client ID (optional; inherits from last working session if omitted)", required = false) @Nullable Long employerId,
			@ToolParam(description = "Employer/client name (optional; matched case-insensitively against registered employers)", required = false) @Nullable String employerName,
			@ToolParam(description = "Hourly rate in EUR (optional; inherits from last working session if omitted)", required = false) @Nullable BigDecimal hourlyRate,
			@ToolParam(description = "Whether the working session is billable (optional; inherits from last working session if omitted)", required = false) @Nullable Boolean billable,
			@ToolParam(description = "Task category (optional; inherits from last working session if omitted)", required = false) @Nullable String taskCategory,
			@ToolParam(description = "Break duration in minutes (default 0)", required = false) @Nullable Integer breakMinutes,
			@ToolParam(description = "Focus rating from 1 to 5", required = false) @Nullable Integer focusRating,
			@ToolParam(description = "Outcome summary of what was accomplished", required = false) @Nullable String outcome,
			@ToolParam(description = "Notes or reflection comment", required = false) @Nullable String comment,
			@ToolParam(description = "Inherit omitted employer, project, hourlyRate, billable, and taskCategory from the most recent working session (default true)", required = false) @Nullable Boolean inheritFromLast) {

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
		Optional<WorkingSession> lastOpt = shouldInherit ? workingRepo.findFirstByOrderByStartDesc() : Optional.empty();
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

		WorkingSession ws = new WorkingSession();
		ws.setEmployer(resolvedEmployer);
		ws.setProject(resolvedProject);
		ws.setHourlyRate(resolvedHourlyRate);
		ws.setBillable(resolvedBillable);
		ws.setTaskCategory(resolvedTaskCategory);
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
		res.put("sessionStatus", ws.getStatus());
		res.put("start", ws.getStart().toString());
		res.put("end", ws.getEnd() != null ? ws.getEnd().toString() : null);
		res.put("breakMinutes", bMinutes);
		if (ws.getEnd() != null) {
			long totalMinutes = Duration.between(ws.getStart(), ws.getEnd()).toMinutes();
			res.put("durationMinutes", totalMinutes);
			res.put("netDurationMinutes", Math.max(0L, totalMinutes - bMinutes));
		}
		res.put("employerId", ws.getEmployer() != null ? ws.getEmployer().getId() : null);
		res.put("employerName", ws.getEmployer() != null ? ws.getEmployer().getName() : null);
		res.put("project", ws.getProject());
		res.put("hourlyRate", ws.getHourlyRate());
		res.put("billable", ws.getBillable());
		res.put("taskCategory", ws.getTaskCategory());
		res.put("inheritedFields", inheritedFields);
		return res;
	}

	private String getSessionTypeName(Session s) {
		if (s instanceof CodingSession) return "CODING";
		if (s instanceof WorkingSession) return "WORKING";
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
