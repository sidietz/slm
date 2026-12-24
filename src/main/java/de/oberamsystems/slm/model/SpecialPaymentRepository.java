package de.oberamsystems.slm.model;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SpecialPaymentRepository extends JpaRepository<SpecialPayment, UUID> {

	List<SpecialPayment> findByWorkingContractIdOrderByPaymentDateDesc(UUID workingContractId);

	List<SpecialPayment> findAllByOrderByPaymentDateDesc();
}
