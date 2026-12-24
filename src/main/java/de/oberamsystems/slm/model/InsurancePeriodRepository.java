package de.oberamsystems.slm.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface InsurancePeriodRepository extends JpaRepository<InsurancePeriod, UUID> {

	List<InsurancePeriod> findAllByOrderByValidFromDesc();

	Optional<InsurancePeriod> findByValidToIsNull();
}
