package de.oberamsystems.slm.model;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkingContractRepository extends JpaRepository<WorkingContract, UUID> {

	List<WorkingContract> findByActiveTrueOrderByStartDateDescTitleAsc();

	List<WorkingContract> findAllByOrderByActiveDescStartDateDescTitleAsc();
}
