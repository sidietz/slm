package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.model.CareInsuranceType;
import de.oberamsystems.slm.model.HealthInsuranceType;
import de.oberamsystems.slm.model.InsurancePeriod;
import de.oberamsystems.slm.model.InsurancePeriodRepository;

@Service
public class InsurancePeriodService {

	private final InsurancePeriodRepository repo;

	public InsurancePeriodService(InsurancePeriodRepository repo) {
		this.repo = repo;
	}

	public List<InsurancePeriod> listAllPeriods() {
		return repo.findAllByOrderByValidFromDesc();
	}

	public Optional<InsurancePeriod> findActivePeriod() {
		return repo.findByValidToIsNull();
	}

	@Transactional
	public InsurancePeriod addInsurancePeriod(
			String providerName,
			HealthInsuranceType healthInsuranceType,
			@Nullable BigDecimal gkvZusatzbeitragPct,
			@Nullable BigDecimal pkvMonthlyEmployee,
			CareInsuranceType careInsuranceType,
			@Nullable BigDecimal ppvMonthlyEmployee,
			@Nullable BigDecimal selfPaidStudentKvPvMonthly,
			LocalDate validFrom,
			@Nullable String notes) {

		if (providerName == null || providerName.isBlank()) {
			throw new IllegalArgumentException("Insurance provider name is required (e.g. TK, AOK Bayern, Debeka PKV).");
		}

		Optional<InsurancePeriod> currentOpt = repo.findByValidToIsNull();
		if (currentOpt.isPresent()) {
			InsurancePeriod current = currentOpt.get();
			if (!validFrom.isAfter(current.getValidFrom())) {
				throw new IllegalArgumentException(
						"New insurance period validFrom (" + validFrom + ") must be after current active period start ("
								+ current.getValidFrom() + ").");
			}
			current.setValidTo(validFrom.minusDays(1));
			repo.saveAndFlush(current);
		}

		InsurancePeriod next = new InsurancePeriod();
		next.setProviderName(providerName.trim());
		next.setHealthInsuranceType(healthInsuranceType);
		next.setGkvZusatzbeitragPct(healthInsuranceType == HealthInsuranceType.GKV
				? (gkvZusatzbeitragPct != null ? gkvZusatzbeitragPct : new BigDecimal("2.50"))
				: null);
		next.setPkvMonthlyEmployee(healthInsuranceType == HealthInsuranceType.PKV ? pkvMonthlyEmployee : null);
		next.setCareInsuranceType(careInsuranceType);
		next.setPpvMonthlyEmployee(careInsuranceType == CareInsuranceType.PPV ? ppvMonthlyEmployee : null);
		next.setSelfPaidStudentKvPvMonthly(selfPaidStudentKvPvMonthly);
		next.setValidFrom(validFrom);
		next.setValidTo(null);
		next.setNotes(notes);
		return repo.saveAndFlush(next);
	}

	@Transactional
	public void deleteInsurancePeriod(UUID id) {
		repo.deleteById(id);
	}

	public InsurancePeriod resolveForDate(LocalDate date) {
		List<InsurancePeriod> periods = repo.findAllByOrderByValidFromDesc();
		for (InsurancePeriod ip : periods) {
			boolean afterOrEqStart = !date.isBefore(ip.getValidFrom());
			boolean beforeOrEqEnd = ip.getValidTo() == null || !date.isAfter(ip.getValidTo());
			if (afterOrEqStart && beforeOrEqEnd) {
				return ip;
			}
		}
		if (!periods.isEmpty()) {
			return periods.get(periods.size() - 1);
		}
		return InsurancePeriod.defaultStatutory();
	}
}
