package de.oberamsystems.slm.model;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LabReportOcrJobRepository extends JpaRepository<LabReportOcrJob, UUID> {

	@EntityGraph(attributePaths = { "vaultDocument", "labReport" })
	Optional<LabReportOcrJob> findWithDetailsById(UUID id);
}
