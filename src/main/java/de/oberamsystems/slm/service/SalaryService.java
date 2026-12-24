package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.Employer;
import de.oberamsystems.slm.model.EmployerRepository;
import de.oberamsystems.slm.model.PayType;
import de.oberamsystems.slm.model.SalaryPeriod;
import de.oberamsystems.slm.model.SalaryPeriodRepository;
import de.oberamsystems.slm.model.SpecialPayment;
import de.oberamsystems.slm.model.SpecialPaymentRepository;
import de.oberamsystems.slm.model.WorkingContract;
import de.oberamsystems.slm.model.WorkingContractRepository;
import de.oberamsystems.slm.model.WorkingSession;
import de.oberamsystems.slm.model.WorkingSessionRepository;
import de.oberamsystems.slm.util.SalaryTimeRange;

@Service
public class SalaryService {

	private static final BigDecimal SECONDS_PER_HOUR = BigDecimal.valueOf(3600);
	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
	private static final String DIRECT_EMPLOYER_LABEL = "Direct / Internal";

	private final WorkingSessionRepository workingSessionRepo;
	private final WorkingContractRepository workingContractRepo;
	private final SalaryPeriodRepository salaryPeriodRepo;
	private final SpecialPaymentRepository specialPaymentRepo;
	private final EmployerRepository employerRepo;

	public SalaryService(
			WorkingSessionRepository workingSessionRepo,
			WorkingContractRepository workingContractRepo,
			SalaryPeriodRepository salaryPeriodRepo,
			SpecialPaymentRepository specialPaymentRepo,
			EmployerRepository employerRepo) {
		this.workingSessionRepo = workingSessionRepo;
		this.workingContractRepo = workingContractRepo;
		this.salaryPeriodRepo = salaryPeriodRepo;
		this.specialPaymentRepo = specialPaymentRepo;
		this.employerRepo = employerRepo;
	}

	public record SalarySessionRow(
			@Nullable UUID id,
			OffsetDateTime start,
			@Nullable OffsetDateTime end,
			@Nullable Long employerId,
			String employerName,
			String contractTitle,
			String project,
			@Nullable String taskCategory,
			PayType payType,
			Duration netDuration,
			BigDecimal netHours,
			@Nullable BigDecimal hourlyRate,
			BigDecimal earnings,
			String formattedNetDuration) {
	}

	public record SpecialPaymentRow(
			@Nullable UUID id,
			LocalDate paymentDate,
			String contractTitle,
			String employerName,
			String paymentTypeLabel,
			boolean einmalbezug,
			@Nullable BigDecimal overtimeHours,
			BigDecimal grossAmount,
			@Nullable String description) {
	}

	public record EmployerBreakdownRow(
			@Nullable Long employerId,
			String employerName,
			int sessionCount,
			Duration totalNetDuration,
			BigDecimal totalHours,
			BigDecimal totalEarnings,
			BigDecimal sharePercent,
			String formattedNetDuration) {
	}

	public record SalaryReport(
			SalaryTimeRange range,
			String windowLabel,
			@Nullable Long employerId,
			BigDecimal totalEarnings,
			BigDecimal regularEarnings,
			BigDecimal fixedSalaryEarnings,
			BigDecimal specialPaymentEarnings,
			Duration totalBillableDuration,
			BigDecimal totalBillableHours,
			String formattedBillableDuration,
			BigDecimal effectiveAverageRate,
			int sessionCount,
			int specialPaymentCount,
			List<EmployerBreakdownRow> employerBreakdown,
			List<SalarySessionRow> sessions,
			List<SpecialPaymentRow> specialPayments) {
	}

	public List<Employer> listEmployersSorted() {
		List<Employer> employers = new ArrayList<>(employerRepo.findAll());
		employers.sort(Comparator.comparing(
				e -> e.getName() != null ? e.getName() : "",
				String.CASE_INSENSITIVE_ORDER));
		return employers;
	}

	public SalaryReport calculateSalary(SalaryTimeRange range, @Nullable Long employerId) {
		return calculateSalary(range, employerId, ZonedDateTime.now(TimeZoneConfig.getZoneId()));
	}

	public SalaryReport calculateSalary(SalaryTimeRange range, @Nullable Long employerId, ZonedDateTime now) {
		List<WorkingSession> allSessions = workingSessionRepo.findAllByOrderByStartDesc();
		List<WorkingContract> allContracts = workingContractRepo.findAllByOrderByActiveDescStartDateDescTitleAsc();
		List<SpecialPayment> allSpecialPayments = specialPaymentRepo.findAllByOrderByPaymentDateDesc();

		BigDecimal hourlyEarnings = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
		BigDecimal fixedEarnings = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
		BigDecimal specialEarnings = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
		long totalSeconds = 0L;
		int sessionCount = 0;

		List<SalarySessionRow> visibleRows = new ArrayList<>();
		List<SpecialPaymentRow> visiblePayments = new ArrayList<>();
		Map<String, EmployerAccumulator> accumulators = new LinkedHashMap<>();

		// 1. Hourly WorkingSessions (using frozen SalaryPeriod)
		for (WorkingSession ws : allSessions) {
			if (!range.matches(ws.getStart(), now)) {
				continue;
			}
			WorkingContract contract = ws.getWorkingContract();
			Employer emp = contract != null ? contract.getEmployer() : null;
			Long empId = emp != null ? emp.getId() : null;
			if (employerId != null && !employerId.equals(empId)) {
				continue;
			}

			String empName = (emp != null && emp.getName() != null && !emp.getName().isBlank())
					? emp.getName()
					: DIRECT_EMPLOYER_LABEL;
			String contractTitle = contract != null ? contract.getTitle() : "(No Contract)";
			String project = (ws.getProject() != null && !ws.getProject().isBlank())
					? ws.getProject()
					: contractTitle;

			SalaryPeriod sp = ws.getSalaryPeriod();
			PayType payType = sp != null ? sp.getPayType() : PayType.HOURLY;
			Duration netDur = computeNetDuration(ws);
			BigDecimal exactHours = BigDecimal.valueOf(netDur.toSeconds())
					.divide(SECONDS_PER_HOUR, 6, RoundingMode.HALF_UP);
			BigDecimal displayHours = exactHours.setScale(2, RoundingMode.HALF_UP);
			@Nullable BigDecimal rate = (sp != null && payType == PayType.HOURLY) ? sp.getHourlyRate() : null;

			BigDecimal sessionEarnings = (payType == PayType.HOURLY && rate != null)
					? exactHours.multiply(rate).setScale(2, RoundingMode.HALF_UP)
					: BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

			sessionCount++;
			totalSeconds += netDur.toSeconds();
			hourlyEarnings = hourlyEarnings.add(sessionEarnings);

			String accKey = (empId != null ? "ID:" + empId : "NAME:" + empName);
			EmployerAccumulator acc = accumulators.computeIfAbsent(accKey,
					k -> new EmployerAccumulator(empId, empName));
			acc.sessionCount++;
			acc.totalSeconds += netDur.toSeconds();
			acc.totalEarnings = acc.totalEarnings.add(sessionEarnings);

			visibleRows.add(new SalarySessionRow(
					ws.getId(),
					ws.getStart(),
					ws.getEnd(),
					empId,
					empName,
					contractTitle,
					project,
					ws.getTaskCategory(),
					payType,
					netDur,
					displayHours,
					rate,
					sessionEarnings,
					formatDuration(netDur)));
		}

		// 2. Fixed Monthly Gross SalaryPeriods across months in range
		LocalDate startDate = resolveStartDate(range, now, allContracts);
		LocalDate endDate = resolveEndDate(range, now);
		List<YearMonth> months = enumerateMonths(startDate, endDate);
		for (WorkingContract contract : allContracts) {
			UUID cId = contract.getId();
			if (cId == null) {
				continue;
			}
			Employer emp = contract.getEmployer();
			Long empId = emp != null ? emp.getId() : null;
			if (employerId != null && !employerId.equals(empId)) {
				continue;
			}
			String empName = (emp != null && emp.getName() != null && !emp.getName().isBlank())
					? emp.getName()
					: DIRECT_EMPLOYER_LABEL;
			List<SalaryPeriod> periods = salaryPeriodRepo.findByWorkingContractIdOrderByValidFromDesc(cId);
			for (YearMonth ym : months) {
				if (ym.atEndOfMonth().isBefore(contract.getStartDate())) {
					continue;
				}
				if (contract.getEndDate() != null && ym.atDay(1).isAfter(contract.getEndDate())) {
					continue;
				}
				BigDecimal monthlyFixed = resolveFixedMonthlyGross(periods, ym);
				if (monthlyFixed.compareTo(BigDecimal.ZERO) > 0) {
					fixedEarnings = fixedEarnings.add(monthlyFixed);
					String accKey = (empId != null ? "ID:" + empId : "NAME:" + empName);
					EmployerAccumulator acc = accumulators.computeIfAbsent(accKey,
							k -> new EmployerAccumulator(empId, empName));
					acc.totalEarnings = acc.totalEarnings.add(monthlyFixed);
				}
			}
		}

		// 3. Special Payments & Overtime Payouts in range
		for (SpecialPayment sp : allSpecialPayments) {
			if (!isDateInRange(sp.getPaymentDate(), range, now)) {
				continue;
			}
			WorkingContract contract = sp.getWorkingContract();
			Employer emp = contract != null ? contract.getEmployer() : null;
			Long empId = emp != null ? emp.getId() : null;
			if (employerId != null && !employerId.equals(empId)) {
				continue;
			}
			String empName = (emp != null && emp.getName() != null && !emp.getName().isBlank())
					? emp.getName()
					: DIRECT_EMPLOYER_LABEL;
			String contractTitle = contract != null ? contract.getTitle() : "(No Contract)";

			specialEarnings = specialEarnings.add(sp.getGrossAmount());
			String accKey = (empId != null ? "ID:" + empId : "NAME:" + empName);
			EmployerAccumulator acc = accumulators.computeIfAbsent(accKey,
					k -> new EmployerAccumulator(empId, empName));
			acc.totalEarnings = acc.totalEarnings.add(sp.getGrossAmount());

			visiblePayments.add(new SpecialPaymentRow(
					sp.getId(),
					sp.getPaymentDate(),
					contractTitle,
					empName,
					sp.getPaymentType().getDisplayName(),
					sp.isEinmalbezug(),
					sp.getOvertimeHours(),
					sp.getGrossAmount().setScale(2, RoundingMode.HALF_UP),
					sp.getDescription()));
		}

		BigDecimal totalEarnings = hourlyEarnings.add(fixedEarnings).add(specialEarnings).setScale(2, RoundingMode.HALF_UP);
		Duration totalDuration = Duration.ofSeconds(totalSeconds);
		BigDecimal exactTotalHours = BigDecimal.valueOf(totalSeconds)
				.divide(SECONDS_PER_HOUR, 6, RoundingMode.HALF_UP);
		BigDecimal totalHours = exactTotalHours.setScale(2, RoundingMode.HALF_UP);
		BigDecimal effectiveAvgRate = totalSeconds > 0
				? totalEarnings.divide(exactTotalHours, 2, RoundingMode.HALF_UP)
				: BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

		List<EmployerBreakdownRow> breakdown = new ArrayList<>();
		for (EmployerAccumulator acc : accumulators.values()) {
			Duration empDur = Duration.ofSeconds(acc.totalSeconds);
			BigDecimal empHours = BigDecimal.valueOf(acc.totalSeconds)
					.divide(SECONDS_PER_HOUR, 2, RoundingMode.HALF_UP);
			BigDecimal sharePct = totalEarnings.compareTo(BigDecimal.ZERO) > 0
					? acc.totalEarnings.multiply(HUNDRED).divide(totalEarnings, 1, RoundingMode.HALF_UP)
					: BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
			breakdown.add(new EmployerBreakdownRow(
					acc.employerId,
					acc.employerName,
					acc.sessionCount,
					empDur,
					empHours,
					acc.totalEarnings.setScale(2, RoundingMode.HALF_UP),
					sharePct,
					formatDuration(empDur)));
		}
		breakdown.sort(Comparator.comparing(EmployerBreakdownRow::totalEarnings).reversed()
				.thenComparing(EmployerBreakdownRow::employerName, String.CASE_INSENSITIVE_ORDER));

		return new SalaryReport(
				range,
				range.formatWindow(now),
				employerId,
				totalEarnings,
				hourlyEarnings.setScale(2, RoundingMode.HALF_UP),
				fixedEarnings.setScale(2, RoundingMode.HALF_UP),
				specialEarnings.setScale(2, RoundingMode.HALF_UP),
				totalDuration,
				totalHours,
				formatDuration(totalDuration),
				effectiveAvgRate,
				sessionCount,
				visiblePayments.size(),
				breakdown,
				visibleRows,
				visiblePayments);
	}

	private BigDecimal resolveFixedMonthlyGross(List<SalaryPeriod> periods, YearMonth ym) {
		LocalDate refDate = ym.atEndOfMonth();
		for (SalaryPeriod sp : periods) {
			boolean afterOrEqStart = !refDate.isBefore(sp.getValidFrom());
			boolean beforeOrEqEnd = sp.getValidTo() == null || !ym.atDay(1).isAfter(sp.getValidTo());
			if (afterOrEqStart && beforeOrEqEnd) {
				if (sp.getPayType() == PayType.MONTHLY_FIXED && sp.getMonthlyGross() != null) {
					return sp.getMonthlyGross();
				}
				return BigDecimal.ZERO;
			}
		}
		return BigDecimal.ZERO;
	}

	private boolean isDateInRange(LocalDate date, SalaryTimeRange range, ZonedDateTime now) {
		if (range == SalaryTimeRange.TOTAL) {
			return true;
		}
		OffsetDateTime start = range.getStartInclusive(now);
		OffsetDateTime end = range.getEndExclusive(now);
		LocalDate startDate = start != null ? start.atZoneSameInstant(now.getZone()).toLocalDate() : LocalDate.MIN;
		LocalDate endExclusive = end != null ? end.atZoneSameInstant(now.getZone()).toLocalDate() : LocalDate.MAX;
		return !date.isBefore(startDate) && date.isBefore(endExclusive);
	}

	private LocalDate resolveStartDate(SalaryTimeRange range, ZonedDateTime now, List<WorkingContract> contracts) {
		OffsetDateTime start = range.getStartInclusive(now);
		if (start != null) {
			return start.atZoneSameInstant(now.getZone()).toLocalDate();
		}
		LocalDate earliest = now.toLocalDate().withDayOfMonth(1);
		for (WorkingContract c : contracts) {
			if (c.getStartDate().isBefore(earliest)) {
				earliest = c.getStartDate();
			}
		}
		return earliest;
	}

	private LocalDate resolveEndDate(SalaryTimeRange range, ZonedDateTime now) {
		OffsetDateTime end = range.getEndExclusive(now);
		if (end != null) {
			return end.atZoneSameInstant(now.getZone()).toLocalDate().minusDays(1);
		}
		return now.toLocalDate();
	}

	private List<YearMonth> enumerateMonths(LocalDate start, LocalDate end) {
		List<YearMonth> list = new ArrayList<>();
		YearMonth cur = YearMonth.from(start);
		YearMonth last = YearMonth.from(end);
		while (!cur.isAfter(last)) {
			list.add(cur);
			cur = cur.plusMonths(1);
		}
		return list;
	}

	public static Duration computeNetDuration(WorkingSession ws) {
		Duration net = ws.getNetDuration();
		if (net != null) {
			return net.isNegative() ? Duration.ZERO : net;
		}
		Duration raw = ws.getDuration();
		if (raw == null && ws.getEnd() != null) {
			raw = Duration.between(ws.getStart(), ws.getEnd());
		}
		if (raw == null) {
			return Duration.ZERO;
		}
		Duration brk = ws.getBreakDuration();
		Duration computed = brk != null ? raw.minus(brk) : raw;
		return computed.isNegative() ? Duration.ZERO : computed;
	}

	public static String formatDuration(Duration duration) {
		long totalMinutes = duration.toMinutes();
		long hours = totalMinutes / 60;
		long minutes = totalMinutes % 60;
		if (hours > 0) {
			return hours + "h " + minutes + "m";
		}
		return minutes + "m";
	}

	private static final class EmployerAccumulator {
		final @Nullable Long employerId;
		final String employerName;
		int sessionCount = 0;
		long totalSeconds = 0L;
		BigDecimal totalEarnings = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

		EmployerAccumulator(@Nullable Long employerId, String employerName) {
			this.employerId = employerId;
			this.employerName = employerName;
		}
	}
}
