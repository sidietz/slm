package de.oberamsystems.slm.model;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface MedicationDoseChangeRepository extends JpaRepository<MedicationDoseChange, UUID> {

	List<MedicationDoseChange> findByMedicationIdOrderByEffectiveDateAsc(UUID medicationId);

	List<MedicationDoseChange> findByMedicationIdOrderByEffectiveDateDesc(UUID medicationId);
}
