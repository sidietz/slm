package de.oberamsystems.slm.service;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountingScheduledTx;
import de.oberamsystems.slm.model.Appointment;
import de.oberamsystems.slm.model.AppointmentRepository;
import de.oberamsystems.slm.model.CalDavTask;
import de.oberamsystems.slm.model.CalDavTaskRepository;
import de.oberamsystems.slm.model.CalendarEvent;
import de.oberamsystems.slm.model.CalendarEventRepository;
import de.oberamsystems.slm.model.Course;
import de.oberamsystems.slm.model.CourseRepository;
import de.oberamsystems.slm.model.Habit;
import de.oberamsystems.slm.model.HabitEntryRepository;
import de.oberamsystems.slm.model.HabitRepository;
import de.oberamsystems.slm.model.HumanEvent;
import de.oberamsystems.slm.model.HumanEventRepository;
import de.oberamsystems.slm.model.Vaccination;
import de.oberamsystems.slm.model.VaultDocument;
import de.oberamsystems.slm.service.CalDavSyncService.CalendarEventView;

@Service
public class DailyBriefingService {

	private static final Logger log = LoggerFactory.getLogger(DailyBriefingService.class);

	public record DailyBriefing(
			LocalDate date,
			List<CalendarEventView> todayCalDavEvents,
			List<CalendarEvent> todayLegacyEvents,
			List<CalDavTask> overdueTasks,
			List<CalDavTask> dueTodayTasks,
			List<HumanEvent> upcomingMilestones,
			List<Appointment> upcomingAppointments,
			List<Course> upcomingExams,
			List<AccountingScheduledTx> dueBills,
			int autoPostedBillsCount,
			List<Habit> habitsPendingToday,
			int totalHabitCount,
			List<VaultDocument> expiringDocuments,
			List<Vaccination> dueVaccinations) {

		public int totalTodayEventsCount() {
			return todayCalDavEvents.size() + todayLegacyEvents.size();
		}

		public int habitsCompletedTodayCount() {
			return Math.max(0, totalHabitCount - habitsPendingToday.size());
		}

		public boolean hasActionableItems() {
			return !todayCalDavEvents.isEmpty()
					|| !todayLegacyEvents.isEmpty()
					|| !overdueTasks.isEmpty()
					|| !dueTodayTasks.isEmpty()
					|| !upcomingMilestones.isEmpty()
					|| !upcomingAppointments.isEmpty()
					|| !upcomingExams.isEmpty()
					|| !dueBills.isEmpty()
					|| autoPostedBillsCount > 0
					|| !expiringDocuments.isEmpty()
					|| !dueVaccinations.isEmpty();
		}
	}

	private final CalDavSyncService calDavSyncService;
	private final CalDavTaskRepository calDavTaskRepo;
	private final CalendarEventRepository legacyEventRepo;
	private final HumanEventRepository humanEventRepo;
	private final AppointmentRepository appointmentRepo;
	private final CourseRepository courseRepo;
	private final AccountingScheduledService scheduledService;
	private final HabitRepository habitRepo;
	private final HabitEntryRepository habitEntryRepo;
	private final VaultDocumentStorageService vaultStorage;
	private final HealthService healthService;

	public DailyBriefingService(
			CalDavSyncService calDavSyncService,
			CalDavTaskRepository calDavTaskRepo,
			CalendarEventRepository legacyEventRepo,
			HumanEventRepository humanEventRepo,
			AppointmentRepository appointmentRepo,
			CourseRepository courseRepo,
			AccountingScheduledService scheduledService,
			HabitRepository habitRepo,
			HabitEntryRepository habitEntryRepo,
			VaultDocumentStorageService vaultStorage,
			HealthService healthService) {
		this.calDavSyncService = calDavSyncService;
		this.calDavTaskRepo = calDavTaskRepo;
		this.legacyEventRepo = legacyEventRepo;
		this.humanEventRepo = humanEventRepo;
		this.appointmentRepo = appointmentRepo;
		this.courseRepo = courseRepo;
		this.scheduledService = scheduledService;
		this.habitRepo = habitRepo;
		this.habitEntryRepo = habitEntryRepo;
		this.vaultStorage = vaultStorage;
		this.healthService = healthService;
	}

	public DailyBriefing buildForToday() {
		return buildForDate(LocalDate.now(TimeZoneConfig.getZoneId()), 0);
	}

	public DailyBriefing buildForDate(LocalDate date, int autoPostedBillsCount) {
		ZoneId zone = TimeZoneConfig.getZoneId();
		OffsetDateTime startOfDay = date.atStartOfDay(zone).toOffsetDateTime();
		OffsetDateTime endOfDay = date.plusDays(1).atStartOfDay(zone).toOffsetDateTime().minusSeconds(1);
		OffsetDateTime nextDayStart = date.plusDays(1).atStartOfDay(zone).toOffsetDateTime();

		List<CalendarEventView> calDavEvents = calDavSyncService.getExpandedEvents(startOfDay, endOfDay, null);
		List<CalendarEvent> legacyEvents = legacyEventRepo.findByStartBetween(
				startOfDay, nextDayStart, Sort.by(Sort.Direction.ASC, "start"));

		List<CalDavTask> overdueTasks = new ArrayList<>();
		List<CalDavTask> dueTodayTasks = new ArrayList<>();
		for (CalDavTask task : calDavTaskRepo.findAllFromEnabledCalendarsOrdered()) {
			if (task.isCompleted() || "CANCELLED".equalsIgnoreCase(task.getStatus()) || task.getDueDate() == null) {
				continue;
			}
			LocalDate dueLocal = task.getDueDate().atZoneSameInstant(zone).toLocalDate();
			if (dueLocal.isBefore(date)) {
				overdueTasks.add(task);
			} else if (dueLocal.isEqual(date)) {
				dueTodayTasks.add(task);
			}
		}
		Comparator<CalDavTask> taskOrder = Comparator
				.comparing(CalDavTask::getDueDate, Comparator.nullsLast(Comparator.naturalOrder()))
				.thenComparingInt(t -> t.getPriority() == 0 ? 99 : t.getPriority())
				.thenComparing(CalDavTask::getSummary, String.CASE_INSENSITIVE_ORDER);
		overdueTasks.sort(taskOrder);
		dueTodayTasks.sort(taskOrder);

		List<HumanEvent> upcomingMilestones = humanEventRepo.findUpcomingEventsWithinDays(7);
		List<Appointment> upcomingAppointments = appointmentRepo.findByStartBetween(
				startOfDay, startOfDay.plusDays(7), Sort.by(Sort.Direction.ASC, "start"));
		List<Course> upcomingExams = courseRepo.findByExamDateBetweenOrderByExamDateAsc(
				startOfDay, startOfDay.plusDays(14));

		List<AccountingScheduledTx> dueBills = List.of();
		try {
			dueBills = scheduledService.getDueSchedules(date);
		} catch (Exception ex) {
			log.debug("Skipping due accounting bills in daily briefing: {}", ex.getMessage());
		}

		List<Habit> allHabits = habitRepo.findAll(Sort.by(Sort.Direction.ASC, "name"));
		Set<Long> completedTodayIds = habitEntryRepo.findHabitIdsCompletedBetween(startOfDay, nextDayStart);
		List<Habit> pendingHabits = allHabits.stream()
				.filter(h -> h.getId() != null && !completedTodayIds.contains(h.getId()))
				.toList();

		List<VaultDocument> expiringDocs = List.of();
		try {
			expiringDocs = vaultStorage.findExpiringDocuments(null);
		} catch (Exception ex) {
			log.debug("Skipping expiring vault documents in daily briefing: {}", ex.getMessage());
		}

		List<Vaccination> dueVaccinations = List.of();
		try {
			dueVaccinations = healthService.findDueVaccinations(30);
		} catch (Exception ex) {
			log.debug("Skipping due vaccinations in daily briefing: {}", ex.getMessage());
		}

		return new DailyBriefing(
				date,
				calDavEvents,
				legacyEvents,
				overdueTasks,
				dueTodayTasks,
				upcomingMilestones,
				upcomingAppointments,
				upcomingExams,
				dueBills,
				autoPostedBillsCount,
				pendingHabits,
				allHabits.size(),
				expiringDocs,
				dueVaccinations);
	}
}
