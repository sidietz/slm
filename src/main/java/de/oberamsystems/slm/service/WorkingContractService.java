package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.model.Employer;
import de.oberamsystems.slm.model.EmployerRepository;
import de.oberamsystems.slm.model.PayType;
import de.oberamsystems.slm.model.SalaryPeriod;
import de.oberamsystems.slm.model.SalaryPeriodRepository;
import de.oberamsystems.slm.model.SpecialPayment;
import de.oberamsystems.slm.model.SpecialPaymentRepository;
import de.oberamsystems.slm.model.SpecialPaymentType;
import de.oberamsystems.slm.model.WorkingContract;
import de.oberamsystems.slm.model.WorkingContractRepository;

@Service
public class WorkingContractService {

	private final WorkingContractRepository contractRepo;
	private final SalaryPeriodRepository salaryPeriodRepo;
	private final SpecialPaymentRepository specialPaymentRepo;
	private final EmployerRepository employerRepo;

	public WorkingContractService(
			WorkingContractRepository contractRepo,
			SalaryPeriodRepository salaryPeriodRepo,
			SpecialPaymentRepository specialPaymentRepo,
			EmployerRepository employerRepo) {
		this.contractRepo = contractRepo;
		this.salaryPeriodRepo = salaryPeriodRepo;
		this.specialPaymentRepo = specialPaymentRepo;
		this.employerRepo = employerRepo;
	}

	public List<WorkingContract> listAllContracts() {
		return contractRepo.findAllByOrderByActiveDescStartDateDescTitleAsc();
	}

	public List<WorkingContract> listActiveContracts() {
		return contractRepo.findByActiveTrueOrderByStartDateDescTitleAsc();
	}

	public List<Employer> listEmployersSorted() {
		return employerRepo.findAll().stream()
				.sorted(Comparator.comparing(e -> e.getName() != null ? e.getName() : "", String.CASE_INSENSITIVE_ORDER))
				.toList();
	}

	public List<SalaryPeriod> listSalaryPeriods(UUID contractId) {
		return salaryPeriodRepo.findByWorkingContractIdOrderByValidFromDesc(contractId);
	}

	public Optional<SalaryPeriod> findActiveSalaryPeriod(UUID contractId) {
		return salaryPeriodRepo.findByWorkingContractIdAndValidToIsNull(contractId);
	}

	public List<SpecialPayment> listSpecialPayments(UUID contractId) {
		return specialPaymentRepo.findByWorkingContractIdOrderByPaymentDateDesc(contractId);
	}

	public List<SpecialPayment> listAllSpecialPayments() {
		return specialPaymentRepo.findAllByOrderByPaymentDateDesc();
	}

	@Transactional
	public WorkingContract createContractWithInitialPeriod(
			WorkingContract contract,
			PayType payType,
			@Nullable BigDecimal hourlyRate,
			@Nullable BigDecimal monthlyGross,
			@Nullable String periodNotes) {
		if (contract.getEmployer() == null) {
			throw new IllegalArgumentException("Employer is required for a working contract.");
		}
		if (contract.getTitle() == null || contract.getTitle().isBlank()) {
			throw new IllegalArgumentException("Contract title is required.");
		}
		validatePayFields(payType, hourlyRate, monthlyGross);

		WorkingContract saved = contractRepo.saveAndFlush(contract);

		SalaryPeriod initial = new SalaryPeriod();
		initial.setWorkingContract(saved);
		initial.setPayType(payType);
		initial.setHourlyRate(payType == PayType.HOURLY ? hourlyRate : null);
		initial.setMonthlyGross(payType == PayType.MONTHLY_FIXED ? monthlyGross : null);
		initial.setValidFrom(saved.getStartDate());
		initial.setValidTo(null);
		initial.setNotes(periodNotes != null && !periodNotes.isBlank() ? periodNotes : "Initial salary period");
		salaryPeriodRepo.saveAndFlush(initial);

		return saved;
	}

	@Transactional
	public SalaryPeriod addSalaryPeriod(
			UUID contractId,
			PayType payType,
			@Nullable BigDecimal hourlyRate,
			@Nullable BigDecimal monthlyGross,
			LocalDate validFrom,
			@Nullable String notes) {
		WorkingContract contract = contractRepo.findById(contractId)
				.orElseThrow(() -> new IllegalArgumentException("Working contract not found: " + contractId));
		validatePayFields(payType, hourlyRate, monthlyGross);

		Optional<SalaryPeriod> currentActiveOpt = salaryPeriodRepo.findByWorkingContractIdAndValidToIsNull(contractId);
		if (currentActiveOpt.isPresent()) {
			SalaryPeriod currentActive = currentActiveOpt.get();
			if (!validFrom.isAfter(currentActive.getValidFrom())) {
				throw new IllegalArgumentException(
						"New salary period validFrom (" + validFrom + ") must be after current active period start ("
								+ currentActive.getValidFrom() + ").");
			}
			currentActive.setValidTo(validFrom.minusDays(1));
			salaryPeriodRepo.saveAndFlush(currentActive);
		}

		SalaryPeriod next = new SalaryPeriod();
		next.setWorkingContract(contract);
		next.setPayType(payType);
		next.setHourlyRate(payType == PayType.HOURLY ? hourlyRate : null);
		next.setMonthlyGross(payType == PayType.MONTHLY_FIXED ? monthlyGross : null);
		next.setValidFrom(validFrom);
		next.setValidTo(null);
		next.setNotes(notes);
		return salaryPeriodRepo.saveAndFlush(next);
	}

	public SalaryPeriod resolveSalaryPeriodForDate(UUID contractId, LocalDate sessionDate) {
		List<SalaryPeriod> periods = salaryPeriodRepo.findByWorkingContractIdOrderByValidFromDesc(contractId);
		for (SalaryPeriod sp : periods) {
			boolean afterOrEqStart = !sessionDate.isBefore(sp.getValidFrom());
			boolean beforeOrEqEnd = sp.getValidTo() == null || !sessionDate.isAfter(sp.getValidTo());
			if (afterOrEqStart && beforeOrEqEnd) {
				return sp;
			}
		}
		return salaryPeriodRepo.findByWorkingContractIdAndValidToIsNull(contractId)
				.orElseThrow(() -> new IllegalStateException(
						"No active salary period found for working contract: " + contractId));
	}

	@Transactional
	public WorkingContract setContractActive(UUID contractId, boolean active, @Nullable LocalDate endDate) {
		WorkingContract contract = contractRepo.findById(contractId)
				.orElseThrow(() -> new IllegalArgumentException("Working contract not found: " + contractId));
		contract.setActive(active);
		if (!active && endDate != null) {
			contract.setEndDate(endDate);
		} else if (active) {
			contract.setEndDate(null);
		}
		return contractRepo.saveAndFlush(contract);
	}

	@Transactional
	public SpecialPayment addSpecialPayment(
			UUID contractId,
			SpecialPaymentType paymentType,
			LocalDate paymentDate,
			BigDecimal grossAmount,
			@Nullable BigDecimal overtimeHours,
			boolean einmalbezug,
			@Nullable String description) {
		WorkingContract contract = contractRepo.findById(contractId)
				.orElseThrow(() -> new IllegalArgumentException("Working contract not found: " + contractId));
		if (grossAmount.compareTo(BigDecimal.ZERO) < 0) {
			throw new IllegalArgumentException("Gross amount must not be negative.");
		}
		SpecialPayment sp = new SpecialPayment();
		sp.setWorkingContract(contract);
		sp.setPaymentType(paymentType);
		sp.setPaymentDate(paymentDate);
		sp.setGrossAmount(grossAmount);
		sp.setOvertimeHours(overtimeHours);
		sp.setEinmalbezug(einmalbezug);
		sp.setDescription(description);
		return specialPaymentRepo.saveAndFlush(sp);
	}

	@Transactional
	public void deleteSpecialPayment(UUID specialPaymentId) {
		specialPaymentRepo.deleteById(specialPaymentId);
	}

	private void validatePayFields(PayType payType, @Nullable BigDecimal hourlyRate, @Nullable BigDecimal monthlyGross) {
		if (payType == PayType.HOURLY && (hourlyRate == null || hourlyRate.compareTo(BigDecimal.ZERO) <= 0)) {
			throw new IllegalArgumentException("Positive hourly rate is required for HOURLY pay type.");
		}
		if (payType == PayType.MONTHLY_FIXED && (monthlyGross == null || monthlyGross.compareTo(BigDecimal.ZERO) <= 0)) {
			throw new IllegalArgumentException("Positive monthly gross is required for MONTHLY_FIXED pay type.");
		}
	}
}
