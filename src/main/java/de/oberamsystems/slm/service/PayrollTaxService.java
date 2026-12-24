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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.CareInsuranceType;
import de.oberamsystems.slm.model.EmploymentType;
import de.oberamsystems.slm.model.HealthInsuranceType;
import de.oberamsystems.slm.model.InsurancePeriod;
import de.oberamsystems.slm.model.PayType;
import de.oberamsystems.slm.model.PensionInsuranceType;
import de.oberamsystems.slm.model.SalaryPeriod;
import de.oberamsystems.slm.model.SalaryPeriodRepository;
import de.oberamsystems.slm.model.SpecialPayment;
import de.oberamsystems.slm.model.SpecialPaymentRepository;
import de.oberamsystems.slm.model.TaxYearParameters;
import de.oberamsystems.slm.model.TaxYearParametersRepository;
import de.oberamsystems.slm.model.WorkingContract;
import de.oberamsystems.slm.model.WorkingContractRepository;
import de.oberamsystems.slm.model.WorkingSession;
import de.oberamsystems.slm.model.WorkingSessionRepository;
import de.oberamsystems.slm.util.SalaryTimeRange;

@Service
public class PayrollTaxService {

	private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
	private static final BigDecimal TWELVE = BigDecimal.valueOf(12);
	private static final BigDecimal TWO = BigDecimal.valueOf(2);
	private static final BigDecimal TEN_THOUSAND = BigDecimal.valueOf(10000);
	private static final BigDecimal SECONDS_PER_HOUR = BigDecimal.valueOf(3600);
	private static final BigDecimal SOLI_MILDERUNG = new BigDecimal("0.119");
	private static final BigDecimal SAXONY_PV_SURCHARGE = new BigDecimal("0.50");

	private final TaxYearParametersRepository taxYearRepo;
	private final WorkingContractRepository contractRepo;
	private final SalaryPeriodRepository salaryPeriodRepo;
	private final WorkingSessionRepository workingSessionRepo;
	private final SpecialPaymentRepository specialPaymentRepo;
	private final InsurancePeriodService insurancePeriodService;

	public PayrollTaxService(
			TaxYearParametersRepository taxYearRepo,
			WorkingContractRepository contractRepo,
			SalaryPeriodRepository salaryPeriodRepo,
			WorkingSessionRepository workingSessionRepo,
			SpecialPaymentRepository specialPaymentRepo,
			InsurancePeriodService insurancePeriodService) {
		this.taxYearRepo = taxYearRepo;
		this.contractRepo = contractRepo;
		this.salaryPeriodRepo = salaryPeriodRepo;
		this.workingSessionRepo = workingSessionRepo;
		this.specialPaymentRepo = specialPaymentRepo;
		this.insurancePeriodService = insurancePeriodService;
	}

	public record PayrollBreakdown(
			@Nullable UUID contractId,
			String contractTitle,
			String employerName,
			EmploymentType employmentType,
			short taxClass,
			String federalState,
			String insuranceProviderLabel,
			int taxYear,
			int monthsCounted,
			boolean midijobApplied,
			BigDecimal regularGross,
			BigDecimal specialPaymentGross,
			BigDecimal totalGross,
			BigDecimal lohnsteuer,
			BigDecimal solidariteatszuschlag,
			BigDecimal kirchensteuer,
			BigDecimal totalTaxes,
			BigDecimal rvEmployee,
			BigDecimal avEmployee,
			BigDecimal kvEmployee,
			BigDecimal pvEmployee,
			BigDecimal totalSocialInsurance,
			BigDecimal netPayroll,
			BigDecimal selfPaidStudentKvPv,
			BigDecimal netAfterStudentKvPv) {
	}

	public record TaxSummaryReport(
			SalaryTimeRange range,
			String windowLabel,
			int taxYear,
			@Nullable UUID selectedContractId,
			BigDecimal totalGross,
			BigDecimal totalRegularGross,
			BigDecimal totalSpecialPaymentGross,
			BigDecimal totalTaxes,
			BigDecimal totalSocialInsurance,
			BigDecimal totalNetPayroll,
			BigDecimal totalSelfPaidStudentKvPv,
			BigDecimal totalNetAfterStudentKvPv,
			List<PayrollBreakdown> contractBreakdowns) {
	}

	public TaxYearParameters getParametersForYear(int year) {
		return taxYearRepo.findById(year)
				.or(() -> taxYearRepo.findTopByOrderByTaxYearDesc())
				.orElseGet(() -> TaxYearParameters.defaultsForYear(year));
	}

	public List<TaxYearParameters> listAllTaxYearParameters() {
		return taxYearRepo.findAllByOrderByTaxYearDesc();
	}

	public TaxYearParameters saveTaxYearParameters(TaxYearParameters params) {
		return taxYearRepo.saveAndFlush(params);
	}

	public TaxSummaryReport calculateTaxSummary(SalaryTimeRange range, @Nullable UUID contractId) {
		return calculateTaxSummary(range, contractId, ZonedDateTime.now(TimeZoneConfig.getZoneId()));
	}

	public TaxSummaryReport calculateTaxSummary(SalaryTimeRange range, @Nullable UUID contractId, ZonedDateTime now) {
		List<WorkingContract> contracts = contractRepo.findAllByOrderByActiveDescStartDateDescTitleAsc();
		if (contractId != null) {
			contracts = contracts.stream()
					.filter(c -> contractId.equals(c.getId()))
					.toList();
		}

		List<WorkingSession> allSessions = workingSessionRepo.findAllByOrderByStartDesc();
		List<SpecialPayment> allSpecialPayments = specialPaymentRepo.findAllByOrderByPaymentDateDesc();

		LocalDate windowStart = resolveWindowStartDate(range, now, allSessions, allSpecialPayments, contracts);
		LocalDate windowEnd = resolveWindowEndDate(range, now);
		int primaryYear = windowEnd.getYear();

		List<YearMonth> months = enumerateMonths(windowStart, windowEnd);
		if (months.isEmpty()) {
			months = List.of(YearMonth.from(now.toLocalDate()));
		}

		List<PayrollBreakdown> breakdowns = new ArrayList<>();
		BigDecimal sumGross = ZERO;
		BigDecimal sumRegular = ZERO;
		BigDecimal sumSpecial = ZERO;
		BigDecimal sumTaxes = ZERO;
		BigDecimal sumSv = ZERO;
		BigDecimal sumNet = ZERO;
		// Deduplicate person-level self-paid student KV/PV across concurrent contracts by YearMonth
		Map<YearMonth, BigDecimal> personStudentKvPvByMonth = new LinkedHashMap<>();

		for (WorkingContract contract : contracts) {
			UUID cId = contract.getId();
			if (cId == null) {
				continue;
			}
			List<SalaryPeriod> periods = salaryPeriodRepo.findByWorkingContractIdOrderByValidFromDesc(cId);
			List<WorkingSession> contractSessions = allSessions.stream()
					.filter(ws -> ws.getWorkingContract() != null && cId.equals(ws.getWorkingContract().getId()))
					.filter(ws -> range.matches(ws.getStart(), now))
					.toList();
			List<SpecialPayment> contractPayments = allSpecialPayments.stream()
					.filter(sp -> sp.getWorkingContract() != null && cId.equals(sp.getWorkingContract().getId()))
					.filter(sp -> isDateInRange(sp.getPaymentDate(), range, now))
					.toList();

			PayrollBreakdown bd = calculateContractOverMonths(
					contract, periods, contractSessions, contractPayments, months, personStudentKvPvByMonth);
			if (bd.totalGross().compareTo(BigDecimal.ZERO) > 0 || contract.isActive()) {
				breakdowns.add(bd);
				sumGross = sumGross.add(bd.totalGross());
				sumRegular = sumRegular.add(bd.regularGross());
				sumSpecial = sumSpecial.add(bd.specialPaymentGross());
				sumTaxes = sumTaxes.add(bd.totalTaxes());
				sumSv = sumSv.add(bd.totalSocialInsurance());
				sumNet = sumNet.add(bd.netPayroll());
			}
		}

		BigDecimal sumStudentKv = personStudentKvPvByMonth.values().stream()
				.reduce(ZERO, BigDecimal::add);
		BigDecimal sumNetAfter = scale2(sumNet.subtract(sumStudentKv));

		return new TaxSummaryReport(
				range,
				range.formatWindow(now),
				primaryYear,
				contractId,
				scale2(sumGross),
				scale2(sumRegular),
				scale2(sumSpecial),
				scale2(sumTaxes),
				scale2(sumSv),
				scale2(sumNet),
				scale2(sumStudentKv),
				sumNetAfter,
				breakdowns);
	}

	private PayrollBreakdown calculateContractOverMonths(
			WorkingContract contract,
			List<SalaryPeriod> periods,
			List<WorkingSession> sessions,
			List<SpecialPayment> specialPayments,
			List<YearMonth> months,
			Map<YearMonth, BigDecimal> personStudentKvPvByMonth) {

		Map<YearMonth, BigDecimal> regularByMonth = new LinkedHashMap<>();
		Map<YearMonth, BigDecimal> einmalByMonth = new LinkedHashMap<>();

		for (YearMonth ym : months) {
			LocalDate firstOfMonth = ym.atDay(1);
			LocalDate lastOfMonth = ym.atEndOfMonth();
			if (lastOfMonth.isBefore(contract.getStartDate())) {
				continue;
			}
			if (contract.getEndDate() != null && firstOfMonth.isAfter(contract.getEndDate())) {
				continue;
			}

			BigDecimal fixedGross = resolveFixedMonthlyGross(periods, ym);
			if (fixedGross.compareTo(BigDecimal.ZERO) > 0) {
				regularByMonth.merge(ym, fixedGross, BigDecimal::add);
			}
		}

		for (WorkingSession ws : sessions) {
			SalaryPeriod sp = ws.getSalaryPeriod();
			if (sp != null && sp.getPayType() == PayType.HOURLY && sp.getHourlyRate() != null) {
				Duration netDur = SalaryService.computeNetDuration(ws);
				BigDecimal hours = BigDecimal.valueOf(netDur.toSeconds())
						.divide(SECONDS_PER_HOUR, 6, RoundingMode.HALF_UP);
				BigDecimal amt = hours.multiply(sp.getHourlyRate()).setScale(2, RoundingMode.HALF_UP);
				YearMonth ym = YearMonth.from(ws.getStart().atZoneSameInstant(TimeZoneConfig.getZoneId()).toLocalDate());
				regularByMonth.merge(ym, amt, BigDecimal::add);
			}
		}

		for (SpecialPayment sp : specialPayments) {
			YearMonth ym = YearMonth.from(sp.getPaymentDate());
			if (sp.isEinmalbezug()) {
				einmalByMonth.merge(ym, sp.getGrossAmount(), BigDecimal::add);
			} else {
				regularByMonth.merge(ym, sp.getGrossAmount(), BigDecimal::add);
			}
		}

		List<YearMonth> activeMonths = new ArrayList<>();
		for (YearMonth ym : months) {
			if (regularByMonth.containsKey(ym) || einmalByMonth.containsKey(ym)) {
				activeMonths.add(ym);
			}
		}
		activeMonths.sort(Comparator.naturalOrder());

		BigDecimal totalReg = ZERO;
		BigDecimal totalSpec = ZERO;
		BigDecimal totalLst = ZERO;
		BigDecimal totalSoli = ZERO;
		BigDecimal totalKist = ZERO;
		BigDecimal totalRv = ZERO;
		BigDecimal totalAv = ZERO;
		BigDecimal totalKv = ZERO;
		BigDecimal totalPv = ZERO;
		BigDecimal totalStudentKv = ZERO;
		boolean anyMidijob = false;
		int lastYear = months.get(months.size() - 1).getYear();
		Set<String> providerLabels = new LinkedHashSet<>();

		for (YearMonth ym : activeMonths) {
			lastYear = ym.getYear();
			TaxYearParameters params = getParametersForYear(ym.getYear());
			InsurancePeriod ins = insurancePeriodService.resolveForDate(ym.atEndOfMonth());
			providerLabels.add(formatInsuranceLabel(ins));

			BigDecimal reg = regularByMonth.getOrDefault(ym, ZERO);
			BigDecimal einmal = einmalByMonth.getOrDefault(ym, ZERO);
			PayrollBreakdown m = calculateMonthlyPayroll(contract, ins, reg, einmal, params);

			totalReg = totalReg.add(m.regularGross());
			totalSpec = totalSpec.add(m.specialPaymentGross());
			totalLst = totalLst.add(m.lohnsteuer());
			totalSoli = totalSoli.add(m.solidariteatszuschlag());
			totalKist = totalKist.add(m.kirchensteuer());
			totalRv = totalRv.add(m.rvEmployee());
			totalAv = totalAv.add(m.avEmployee());
			totalKv = totalKv.add(m.kvEmployee());
			totalPv = totalPv.add(m.pvEmployee());
			totalStudentKv = totalStudentKv.add(m.selfPaidStudentKvPv());
			if (m.selfPaidStudentKvPv().compareTo(BigDecimal.ZERO) > 0) {
				personStudentKvPvByMonth.putIfAbsent(ym, m.selfPaidStudentKvPv());
			}
			if (m.midijobApplied()) {
				anyMidijob = true;
			}
		}

		if (providerLabels.isEmpty()) {
			InsurancePeriod currentIns = insurancePeriodService.resolveForDate(months.get(months.size() - 1).atEndOfMonth());
			providerLabels.add(formatInsuranceLabel(currentIns));
		}

		BigDecimal totalGross = scale2(totalReg.add(totalSpec));
		BigDecimal totalTaxes = scale2(totalLst.add(totalSoli).add(totalKist));
		BigDecimal totalSv = scale2(totalRv.add(totalAv).add(totalKv).add(totalPv));
		BigDecimal netPayroll = scale2(totalGross.subtract(totalTaxes).subtract(totalSv));
		BigDecimal netAfter = scale2(netPayroll.subtract(totalStudentKv));
		String empName = contract.getEmployer() != null && contract.getEmployer().getName() != null
				? contract.getEmployer().getName()
				: "Unknown Employer";

		return new PayrollBreakdown(
				contract.getId(),
				contract.getTitle(),
				empName,
				contract.getEmploymentType(),
				contract.getTaxClass(),
				contract.getFederalState(),
				String.join(" → ", providerLabels),
				lastYear,
				activeMonths.size(),
				anyMidijob,
				scale2(totalReg),
				scale2(totalSpec),
				totalGross,
				scale2(totalLst),
				scale2(totalSoli),
				scale2(totalKist),
				totalTaxes,
				scale2(totalRv),
				scale2(totalAv),
				scale2(totalKv),
				scale2(totalPv),
				totalSv,
				netPayroll,
				scale2(totalStudentKv),
				netAfter);
	}

	/**
	 * Pure, deterministic single-month German Brutto-Netto payroll calculation (unit-testable without DB).
	 */
	public PayrollBreakdown calculateMonthlyPayroll(
			WorkingContract contract,
			InsurancePeriod insurance,
			BigDecimal regularMonthlyGross,
			BigDecimal einmalbezugGross,
			TaxYearParameters params) {

		BigDecimal regGross = scale2(regularMonthlyGross.max(BigDecimal.ZERO));
		BigDecimal specGross = scale2(einmalbezugGross.max(BigDecimal.ZERO));
		BigDecimal totalGross = scale2(regGross.add(specGross));

		EmploymentType empType = contract.getEmploymentType();
		boolean isMinijob = (empType == EmploymentType.MINIJOB)
				|| (empType == EmploymentType.REGULAR && totalGross.compareTo(params.getMinijobLimitMonthly()) <= 0 && totalGross.compareTo(BigDecimal.ZERO) > 0 && contract.isMinijobPauschalsteuer());
		boolean isWerkstudent = (empType == EmploymentType.WERKSTUDENT);

		boolean midijobApplied = !isMinijob
				&& regGross.compareTo(params.getMinijobLimitMonthly()) > 0
				&& regGross.compareTo(params.getMidijobLimitMonthly()) <= 0;

		// 1. Social Insurance on Regular Monthly Gross
		BigDecimal svBaseRegular = midijobApplied
				? computeMidijobEmployeeBasis(regGross, params)
				: regGross;

		BigDecimal rvReg = computeRvEmployee(contract, svBaseRegular, regGross, isMinijob, params);
		BigDecimal avReg = computeAvEmployee(svBaseRegular, isMinijob, isWerkstudent, params);
		BigDecimal kvReg = computeKvEmployee(insurance, svBaseRegular, isMinijob, isWerkstudent, params);
		BigDecimal pvReg = computePvEmployee(contract, insurance, svBaseRegular, isMinijob, isWerkstudent, params);

		// 2. Social Insurance on Einmalbezug (checked against annualized BBG headroom)
		BigDecimal rvSpec = ZERO;
		BigDecimal avSpec = ZERO;
		BigDecimal kvSpec = ZERO;
		BigDecimal pvSpec = ZERO;
		if (specGross.compareTo(BigDecimal.ZERO) > 0) {
			BigDecimal annualReg = regGross.multiply(TWELVE);
			BigDecimal rvHeadroom = params.getBbgRvAvMonthly().multiply(TWELVE).subtract(annualReg).max(BigDecimal.ZERO);
			BigDecimal kvHeadroom = params.getBbgKvPvMonthly().multiply(TWELVE).subtract(annualReg).max(BigDecimal.ZERO);
			BigDecimal rvSpecBase = specGross.min(rvHeadroom);
			BigDecimal kvSpecBase = specGross.min(kvHeadroom);

			if (isMinijob) {
				if (contract.getPensionInsuranceType() == PensionInsuranceType.GRV) {
					rvSpec = pct(rvSpecBase, params.getRvMinijobEmployeeRatePct());
				}
			} else {
				if (contract.getPensionInsuranceType() == PensionInsuranceType.GRV) {
					rvSpec = pct(rvSpecBase, params.getRvTotalRatePct().divide(TWO, 4, RoundingMode.HALF_UP));
				}
				if (!isWerkstudent) {
					avSpec = pct(rvSpecBase, params.getAvTotalRatePct().divide(TWO, 4, RoundingMode.HALF_UP));
					if (insurance.getHealthInsuranceType() == HealthInsuranceType.GKV) {
						BigDecimal zusatz = insurance.getGkvZusatzbeitragPct() != null ? insurance.getGkvZusatzbeitragPct() : BigDecimal.ZERO;
						kvSpec = pct(kvSpecBase, params.getGkvBaseRatePct().add(zusatz).divide(TWO, 4, RoundingMode.HALF_UP));
					}
					if (insurance.getCareInsuranceType() == CareInsuranceType.GPV) {
						pvSpec = pct(kvSpecBase, computeGpvEmployeeRatePct(contract, params));
					}
				}
			}
		}

		BigDecimal rv = scale2(rvReg.add(rvSpec));
		BigDecimal av = scale2(avReg.add(avSpec));
		BigDecimal kv = scale2(kvReg.add(kvSpec));
		BigDecimal pv = scale2(pvReg.add(pvSpec));
		BigDecimal totalSv = scale2(rv.add(av).add(kv).add(pv));

		// Self-paid Student KV/PV (person-level from InsurancePeriod, tracked under Werkstudent)
		BigDecimal selfPaidStudentKvPv = (isWerkstudent && insurance.getSelfPaidStudentKvPvMonthly() != null
				&& totalGross.compareTo(BigDecimal.ZERO) > 0)
				? scale2(insurance.getSelfPaidStudentKvPvMonthly())
				: ZERO;

		// 3. Income Tax (Lohnsteuer), Soli & Kirchensteuer
		BigDecimal lst = ZERO;
		BigDecimal soli = ZERO;
		BigDecimal kist = ZERO;

		if (totalGross.compareTo(BigDecimal.ZERO) > 0 && !(isMinijob && contract.isMinijobPauschalsteuer())) {
			BigDecimal annualRegGross = regGross.multiply(TWELVE);
			BigDecimal annualVorsorgeBase = computeAnnualVorsorgepauschale(
					contract, annualRegGross, rvReg.multiply(TWELVE), kvReg.multiply(TWELVE),
					pvReg.multiply(TWELVE), selfPaidStudentKvPv.multiply(TWELVE));

			BigDecimal annualLstReg = computeAnnualLohnsteuer(contract, annualRegGross, annualVorsorgeBase, params);
			BigDecimal annualSoliReg = computeAnnualSoli(contract.getTaxClass(), annualLstReg, params);
			BigDecimal annualKistReg = computeAnnualKist(contract, annualLstReg, params);

			BigDecimal monthlyLstReg = annualLstReg.divide(TWELVE, 2, RoundingMode.HALF_UP);
			BigDecimal monthlySoliReg = annualSoliReg.divide(TWELVE, 2, RoundingMode.HALF_UP);
			BigDecimal monthlyKistReg = annualKistReg.divide(TWELVE, 2, RoundingMode.HALF_UP);

			// § 39b Abs. 3 EStG difference method for Einmalbezug
			BigDecimal lstSpec = ZERO;
			BigDecimal soliSpec = ZERO;
			BigDecimal kistSpec = ZERO;
			if (specGross.compareTo(BigDecimal.ZERO) > 0) {
				BigDecimal annualWithSpec = annualRegGross.add(specGross);
				BigDecimal annualVorsorgeWithSpec = computeAnnualVorsorgepauschale(
						contract, annualWithSpec, rvReg.multiply(TWELVE).add(rvSpec),
						kvReg.multiply(TWELVE).add(kvSpec), pvReg.multiply(TWELVE).add(pvSpec),
						selfPaidStudentKvPv.multiply(TWELVE));
				BigDecimal annualLstWithSpec = computeAnnualLohnsteuer(contract, annualWithSpec, annualVorsorgeWithSpec, params);
				BigDecimal annualSoliWithSpec = computeAnnualSoli(contract.getTaxClass(), annualLstWithSpec, params);
				BigDecimal annualKistWithSpec = computeAnnualKist(contract, annualLstWithSpec, params);

				lstSpec = scale2(annualLstWithSpec.subtract(annualLstReg).max(BigDecimal.ZERO));
				soliSpec = scale2(annualSoliWithSpec.subtract(annualSoliReg).max(BigDecimal.ZERO));
				kistSpec = scale2(annualKistWithSpec.subtract(annualKistReg).max(BigDecimal.ZERO));
			}

			lst = scale2(monthlyLstReg.add(lstSpec));
			soli = scale2(monthlySoliReg.add(soliSpec));
			kist = scale2(monthlyKistReg.add(kistSpec));
		}

		BigDecimal totalTaxes = scale2(lst.add(soli).add(kist));
		BigDecimal netPayroll = scale2(totalGross.subtract(totalTaxes).subtract(totalSv));
		BigDecimal netAfterStudentKvPv = scale2(netPayroll.subtract(selfPaidStudentKvPv));
		String empName = contract.getEmployer() != null && contract.getEmployer().getName() != null
				? contract.getEmployer().getName()
				: "Unknown Employer";

		return new PayrollBreakdown(
				contract.getId(),
				contract.getTitle(),
				empName,
				empType,
				contract.getTaxClass(),
				contract.getFederalState(),
				formatInsuranceLabel(insurance),
				params.getTaxYear(),
				1,
				midijobApplied,
				regGross,
				specGross,
				totalGross,
				lst,
				soli,
				kist,
				totalTaxes,
				rv,
				av,
				kv,
				pv,
				totalSv,
				netPayroll,
				selfPaidStudentKvPv,
				netAfterStudentKvPv);
	}

	public static String formatInsuranceLabel(InsurancePeriod ins) {
		if (ins.getHealthInsuranceType() == HealthInsuranceType.GKV) {
			BigDecimal zb = ins.getGkvZusatzbeitragPct() != null ? ins.getGkvZusatzbeitragPct() : BigDecimal.ZERO;
			return ins.getProviderName() + " (GKV " + zb + "%)";
		}
		return ins.getProviderName() + " (" + ins.getHealthInsuranceType().name() + ")";
	}

	public BigDecimal computeMidijobEmployeeBasis(BigDecimal gross, TaxYearParameters params) {
		BigDecimal mini = params.getMinijobLimitMonthly();
		BigDecimal midi = params.getMidijobLimitMonthly();
		BigDecimal denom = midi.subtract(mini);
		if (denom.compareTo(BigDecimal.ZERO) <= 0) {
			return gross;
		}
		BigDecimal factor = midi.divide(denom, 6, RoundingMode.HALF_UP);
		return factor.multiply(gross.subtract(mini)).max(BigDecimal.ZERO).min(gross);
	}

	private BigDecimal computeRvEmployee(WorkingContract contract, BigDecimal svBase, BigDecimal actualGross,
			boolean isMinijob, TaxYearParameters params) {
		if (contract.getPensionInsuranceType() != PensionInsuranceType.GRV || actualGross.compareTo(BigDecimal.ZERO) <= 0) {
			return ZERO;
		}
		if (isMinijob) {
			return pct(actualGross, params.getRvMinijobEmployeeRatePct());
		}
		BigDecimal capped = svBase.min(params.getBbgRvAvMonthly());
		return pct(capped, params.getRvTotalRatePct().divide(TWO, 4, RoundingMode.HALF_UP));
	}

	private BigDecimal computeAvEmployee(BigDecimal svBase, boolean isMinijob,
			boolean isWerkstudent, TaxYearParameters params) {
		if (isMinijob || isWerkstudent || svBase.compareTo(BigDecimal.ZERO) <= 0) {
			return ZERO;
		}
		BigDecimal capped = svBase.min(params.getBbgRvAvMonthly());
		return pct(capped, params.getAvTotalRatePct().divide(TWO, 4, RoundingMode.HALF_UP));
	}

	private BigDecimal computeKvEmployee(InsurancePeriod insurance, BigDecimal svBase, boolean isMinijob,
			boolean isWerkstudent, TaxYearParameters params) {
		if (isMinijob || isWerkstudent || svBase.compareTo(BigDecimal.ZERO) <= 0) {
			return ZERO;
		}
		if (insurance.getHealthInsuranceType() == HealthInsuranceType.PKV) {
			return insurance.getPkvMonthlyEmployee() != null ? scale2(insurance.getPkvMonthlyEmployee()) : ZERO;
		}
		if (insurance.getHealthInsuranceType() == HealthInsuranceType.GKV) {
			BigDecimal capped = svBase.min(params.getBbgKvPvMonthly());
			BigDecimal zusatz = insurance.getGkvZusatzbeitragPct() != null ? insurance.getGkvZusatzbeitragPct() : BigDecimal.ZERO;
			return pct(capped, params.getGkvBaseRatePct().add(zusatz).divide(TWO, 4, RoundingMode.HALF_UP));
		}
		return ZERO;
	}

	private BigDecimal computePvEmployee(WorkingContract contract, InsurancePeriod insurance, BigDecimal svBase,
			boolean isMinijob, boolean isWerkstudent, TaxYearParameters params) {
		if (isMinijob || isWerkstudent || svBase.compareTo(BigDecimal.ZERO) <= 0) {
			return ZERO;
		}
		if (insurance.getCareInsuranceType() == CareInsuranceType.PPV) {
			return insurance.getPpvMonthlyEmployee() != null ? scale2(insurance.getPpvMonthlyEmployee()) : ZERO;
		}
		if (insurance.getCareInsuranceType() == CareInsuranceType.GPV) {
			BigDecimal capped = svBase.min(params.getBbgKvPvMonthly());
			return pct(capped, computeGpvEmployeeRatePct(contract, params));
		}
		return ZERO;
	}

	private BigDecimal computeGpvEmployeeRatePct(WorkingContract contract, TaxYearParameters params) {
		BigDecimal empRate = params.getGpvBaseRatePct().divide(TWO, 4, RoundingMode.HALF_UP);
		if ("SN".equalsIgnoreCase(contract.getFederalState())) {
			empRate = empRate.add(SAXONY_PV_SURCHARGE);
		}
		short children = contract.getChildrenCount();
		if (children == 0 && contract.isChildlessOver23()) {
			empRate = empRate.add(params.getGpvChildlessSurchargePct());
		} else if (children >= 2) {
			int discountChildren = Math.min(children - 1, 4);
			empRate = empRate.subtract(params.getGpvChildDiscountPct().multiply(BigDecimal.valueOf(discountChildren)));
		}
		return empRate.max(BigDecimal.ZERO);
	}

	private BigDecimal computeAnnualVorsorgepauschale(
			WorkingContract contract,
			BigDecimal annualGross,
			BigDecimal annualRv,
			BigDecimal annualKv,
			BigDecimal annualPv,
			BigDecimal annualSelfPaidStudentKvPv) {
		BigDecimal kvPvPart = annualKv.add(annualPv).add(annualSelfPaidStudentKvPv);
		BigDecimal minKvPvCap = contract.getTaxClass() == 3 ? new BigDecimal("3000.00") : new BigDecimal("1900.00");
		BigDecimal minKvPv = annualGross.multiply(new BigDecimal("0.12")).min(minKvPvCap);
		return annualRv.add(kvPvPart.max(minKvPv));
	}

	private BigDecimal computeAnnualLohnsteuer(
			WorkingContract contract,
			BigDecimal annualGross,
			BigDecimal annualVorsorge,
			TaxYearParameters params) {
		short tc = contract.getTaxClass();
		BigDecimal wk = (tc == 6) ? BigDecimal.ZERO : params.getWerbungskostenpauschale();
		BigDecimal sa = (tc == 6) ? BigDecimal.ZERO : params.getSonderausgabenpauschale();
		BigDecimal alleinerziehend = BigDecimal.ZERO;
		if (tc == 2) {
			int extraChildren = Math.max(0, contract.getChildrenCount() - 1);
			alleinerziehend = new BigDecimal("4260.00").add(new BigDecimal("240.00").multiply(BigDecimal.valueOf(extraChildren)));
		}

		BigDecimal zve = annualGross.subtract(wk).subtract(sa).subtract(annualVorsorge).subtract(alleinerziehend)
				.max(BigDecimal.ZERO);

		return switch (tc) {
			case 3 -> computeAnnualESt(zve.divide(TWO, 2, RoundingMode.FLOOR), params).multiply(TWO);
			case 5, 6 -> computeAnnualESt(zve.add(params.getGrundfreibetrag()), params);
			default -> computeAnnualESt(zve, params);
		};
	}

	public BigDecimal computeAnnualESt(BigDecimal zveRaw, TaxYearParameters p) {
		BigDecimal zve = zveRaw.setScale(0, RoundingMode.FLOOR);
		BigDecimal gfb = p.getGrundfreibetrag();
		BigDecimal z2 = p.getZone2Limit();
		BigDecimal z3 = p.getZone3Limit();
		BigDecimal z4 = p.getZone4Limit();

		if (zve.compareTo(gfb) <= 0) {
			return ZERO;
		}
		if (zve.compareTo(z2) <= 0) {
			return zone2Tax(zve, gfb, z2).setScale(0, RoundingMode.FLOOR);
		}
		BigDecimal taxAtZ2 = zone2Tax(z2, gfb, z2);
		if (zve.compareTo(z3) <= 0) {
			return zone3Tax(zve, z2, z3, taxAtZ2).setScale(0, RoundingMode.FLOOR);
		}
		BigDecimal taxAtZ3 = zone3Tax(z3, z2, z3, taxAtZ2);
		if (zve.compareTo(z4) <= 0) {
			return taxAtZ3.add(zve.subtract(z3).multiply(new BigDecimal("0.42"))).setScale(0, RoundingMode.FLOOR);
		}
		BigDecimal taxAtZ4 = taxAtZ3.add(z4.subtract(z3).multiply(new BigDecimal("0.42")));
		return taxAtZ4.add(zve.subtract(z4).multiply(new BigDecimal("0.45"))).setScale(0, RoundingMode.FLOOR);
	}

	private BigDecimal zone2Tax(BigDecimal zve, BigDecimal gfb, BigDecimal z2) {
		BigDecimal y = zve.subtract(gfb).divide(TEN_THOUSAND, 8, RoundingMode.HALF_UP);
		BigDecimal span = z2.subtract(gfb).divide(TEN_THOUSAND, 8, RoundingMode.HALF_UP);
		BigDecimal a = new BigDecimal("500.00").divide(span, 6, RoundingMode.HALF_UP);
		return a.multiply(y).add(new BigDecimal("1400.00")).multiply(y);
	}

	private BigDecimal zone3Tax(BigDecimal zve, BigDecimal z2, BigDecimal z3, BigDecimal taxAtZ2) {
		BigDecimal z = zve.subtract(z2).divide(TEN_THOUSAND, 8, RoundingMode.HALF_UP);
		BigDecimal span = z3.subtract(z2).divide(TEN_THOUSAND, 8, RoundingMode.HALF_UP);
		BigDecimal a = new BigDecimal("900.00").divide(span, 6, RoundingMode.HALF_UP);
		return a.multiply(z).add(new BigDecimal("2400.00")).multiply(z).add(taxAtZ2);
	}

	private BigDecimal computeAnnualSoli(short taxClass, BigDecimal annualLst, TaxYearParameters p) {
		BigDecimal freigrenze = (taxClass == 3) ? p.getSoliFreigrenzeSingle().multiply(TWO) : p.getSoliFreigrenzeSingle();
		if (annualLst.compareTo(freigrenze) <= 0) {
			return ZERO;
		}
		BigDecimal full = pct(annualLst, p.getSoliRatePct());
		BigDecimal milderung = annualLst.subtract(freigrenze).multiply(SOLI_MILDERUNG).setScale(2, RoundingMode.HALF_UP);
		return full.min(milderung);
	}

	private BigDecimal computeAnnualKist(WorkingContract contract, BigDecimal annualLst, TaxYearParameters p) {
		if (!contract.isChurchTax() || annualLst.compareTo(BigDecimal.ZERO) <= 0) {
			return ZERO;
		}
		String st = contract.getFederalState().trim().toUpperCase(Locale.ROOT);
		BigDecimal rate = ("BY".equals(st) || "BW".equals(st)) ? p.getKistRateLowPct() : p.getKistRateHighPct();
		return pct(annualLst, rate);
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
				return ZERO;
			}
		}
		return ZERO;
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

	private LocalDate resolveWindowStartDate(SalaryTimeRange range, ZonedDateTime now,
			List<WorkingSession> sessions, List<SpecialPayment> payments, List<WorkingContract> contracts) {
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
		for (WorkingSession ws : sessions) {
			LocalDate d = ws.getStart().atZoneSameInstant(now.getZone()).toLocalDate();
			if (d.isBefore(earliest)) {
				earliest = d;
			}
		}
		for (SpecialPayment sp : payments) {
			if (sp.getPaymentDate().isBefore(earliest)) {
				earliest = sp.getPaymentDate();
			}
		}
		return earliest;
	}

	private LocalDate resolveWindowEndDate(SalaryTimeRange range, ZonedDateTime now) {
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

	private static BigDecimal pct(BigDecimal base, BigDecimal ratePct) {
		return base.multiply(ratePct).divide(HUNDRED, 2, RoundingMode.HALF_UP);
	}

	private static BigDecimal scale2(BigDecimal val) {
		return val.setScale(2, RoundingMode.HALF_UP);
	}
}
