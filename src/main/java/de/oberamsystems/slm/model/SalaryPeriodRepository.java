package de.oberamsystems.slm.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SalaryPeriodRepository extends JpaRepository<SalaryPeriod, UUID> {

	List<SalaryPeriod> findByWorkingContractIdOrderByValidFromDesc(UUID workingContractId);

	Optional<SalaryPeriod> findByWorkingContractIdAndValidToIsNull(UUID workingContractId);
}
