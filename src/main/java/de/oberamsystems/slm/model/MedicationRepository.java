package de.oberamsystems.slm.model;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface MedicationRepository extends JpaRepository<Medication, UUID> {

	@EntityGraph(attributePaths = { "prescribingDoctor" })
	List<Medication> findAllByOrderByNameAsc();

	@EntityGraph(attributePaths = { "prescribingDoctor" })
	List<Medication> findByEndDateIsNullOrderByNameAsc();
}
