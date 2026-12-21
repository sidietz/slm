package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.OffsetDateTime;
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
import de.oberamsystems.slm.model.WorkingSession;
import de.oberamsystems.slm.model.WorkingSessionRepository;
import de.oberamsystems.slm.util.SalaryTimeRange;

@Service
public class SalaryService {

	private static final BigDecimal SECONDS_PER_HOUR = BigDecimal.valueOf(3600);
	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
	private static final String DIRECT_EMPLOYER_LABEL = "Direct / Internal";

	private final WorkingSessionRepository workingSessionRepo;
	private final EmployerRepository employerRepo;

	public SalaryService(WorkingSessionRepository workingSessionRepo, EmployerRepository employerRepo) {
		this.workingSessionRepo = workingSessionRepo;
		this.employerRepo = employerRepo;
	}

	public record SalarySessionRow(
			@Nullable UUID id,
			OffsetDateTime start,
			@Nullable OffsetDateTime end,
			@Nullable Long employerId,
			String employerName,
			String project,
			@Nullable String taskCategory,
			boolean billable,
			Duration netDuration,
			BigDecimal netHours,
			@Nullable BigDecimal hourlyRate,
			BigDecimal earnings,
			boolean missingRate,
			String formattedNetDuration) {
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
			boolean includeNonBillable,
			BigDecimal totalEarnings,
			Duration totalBillableDuration,
			BigDecimal totalBillableHours,
			String formattedBillableDuration,
			BigDecimal effectiveAverageRate,
			int billableSessionCount,
			int nonBillableSessionCount,
			int missingRateCount,
			List<EmployerBreakdownRow> employerBreakdown,
			List<SalarySessionRow> sessions) {
	}

	public List<Employer> listEmployersSorted() {
		List<Employer> employers = new ArrayList<>(employerRepo.findAll());
		employers.sort(Comparator.comparing(
				e -> e.getName() != null ? e.getName() : "",
				String.CASE_INSENSITIVE_ORDER));
		return employers;
	}

	public SalaryReport calculateSalary(SalaryTimeRange range, @Nullable Long employerId, boolean includeNonBillable) {
		return calculateSalary(range, employerId, includeNonBillable, ZonedDateTime.now(TimeZoneConfig.getZoneId()));
	}

	public SalaryReport calculateSalary(SalaryTimeRange range, @Nullable Long employerId, boolean includeNonBillable,
			ZonedDateTime now) {
		List<WorkingSession> allSessions = workingSessionRepo.findAllByOrderByStartDesc();

		BigDecimal totalEarnings = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
		long totalBillableSeconds = 0L;
		int billableCount = 0;
		int nonBillableCount = 0;
		int missingRateCount = 0;

		List<SalarySessionRow> visibleRows = new ArrayList<>();
		Map<String, EmployerAccumulator> accumulators = new LinkedHashMap<>();

		for (WorkingSession ws : allSessions) {
			if (!range.matches(ws.getStart(), now)) {
				continue;
			}
			Employer emp = ws.getEmployer();
			Long empId = emp != null ? emp.getId() : null;
			if (employerId != null && !employerId.equals(empId)) {
				continue;
			}

			String empName = (emp != null && emp.getName() != null && !emp.getName().isBlank())
					? emp.getName()
					: DIRECT_EMPLOYER_LABEL;
			String project = (ws.getProject() != null && !ws.getProject().isBlank())
					? ws.getProject()
					: "(Untitled Project)";
			boolean billable = Boolean.TRUE.equals(ws.getBillable());
			Duration netDur = computeNetDuration(ws);
			BigDecimal exactHours = BigDecimal.valueOf(netDur.toSeconds())
					.divide(SECONDS_PER_HOUR, 6, RoundingMode.HALF_UP);
			BigDecimal displayHours = exactHours.setScale(2, RoundingMode.HALF_UP);
			@Nullable BigDecimal rate = ws.getHourlyRate();
			boolean missingRate = billable && rate == null;

			BigDecimal sessionEarnings;
			if (billable && rate != null) {
				sessionEarnings = exactHours.multiply(rate).setScale(2, RoundingMode.HALF_UP);
			} else {
				sessionEarnings = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
			}

			if (billable) {
				billableCount++;
				totalBillableSeconds += netDur.toSeconds();
				totalEarnings = totalEarnings.add(sessionEarnings);
				if (missingRate) {
					missingRateCount++;
				}

				String accKey = (empId != null ? "ID:" + empId : "NAME:" + empName);
				EmployerAccumulator acc = accumulators.computeIfAbsent(accKey,
						k -> new EmployerAccumulator(empId, empName));
				acc.sessionCount++;
				acc.totalSeconds += netDur.toSeconds();
				acc.totalEarnings = acc.totalEarnings.add(sessionEarnings);
			} else {
				nonBillableCount++;
			}

			if (billable || includeNonBillable) {
				visibleRows.add(new SalarySessionRow(
						ws.getId(),
						ws.getStart(),
						ws.getEnd(),
						empId,
						empName,
						project,
						ws.getTaskCategory(),
						billable,
						netDur,
						displayHours,
						rate,
						sessionEarnings,
						missingRate,
						formatDuration(netDur)));
			}
		}

		Duration totalBillableDuration = Duration.ofSeconds(totalBillableSeconds);
		BigDecimal exactTotalHours = BigDecimal.valueOf(totalBillableSeconds)
				.divide(SECONDS_PER_HOUR, 6, RoundingMode.HALF_UP);
		BigDecimal totalBillableHours = exactTotalHours.setScale(2, RoundingMode.HALF_UP);
		BigDecimal effectiveAvgRate = totalBillableSeconds > 0
				? totalEarnings.divide(exactTotalHours, 2, RoundingMode.HALF_UP)
				: BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

		BigDecimal finalTotalEarnings = totalEarnings;
		List<EmployerBreakdownRow> breakdown = new ArrayList<>();
		for (EmployerAccumulator acc : accumulators.values()) {
			Duration empDur = Duration.ofSeconds(acc.totalSeconds);
			BigDecimal empHours = BigDecimal.valueOf(acc.totalSeconds)
					.divide(SECONDS_PER_HOUR, 2, RoundingMode.HALF_UP);
			BigDecimal sharePct = finalTotalEarnings.compareTo(BigDecimal.ZERO) > 0
					? acc.totalEarnings.multiply(HUNDRED).divide(finalTotalEarnings, 1, RoundingMode.HALF_UP)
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
				includeNonBillable,
				totalEarnings.setScale(2, RoundingMode.HALF_UP),
				totalBillableDuration,
				totalBillableHours,
				formatDuration(totalBillableDuration),
				effectiveAvgRate,
				billableCount,
				nonBillableCount,
				missingRateCount,
				breakdown,
				visibleRows);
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
