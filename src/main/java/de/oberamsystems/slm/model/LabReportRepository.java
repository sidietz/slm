package de.oberamsystems.slm.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LabReportRepository extends JpaRepository<LabReport, UUID> {

	@EntityGraph(attributePaths = { "doctor", "appointment", "vaultDocument" })
	List<LabReport> findAllByOrderByReportDateDescCreatedAtDesc();

	@EntityGraph(attributePaths = { "doctor", "appointment", "vaultDocument" })
	Optional<LabReport> findWithDetailsById(UUID id);
}
