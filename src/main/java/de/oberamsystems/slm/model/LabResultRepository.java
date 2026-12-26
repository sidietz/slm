package de.oberamsystems.slm.model;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LabResultRepository extends JpaRepository<LabResult, UUID> {

	@EntityGraph(attributePaths = { "labReport", "medication" })
	List<LabResult> findByLabReportIdOrderByCategoryAscAnalyteNameAsc(UUID labReportId);

	@EntityGraph(attributePaths = { "labReport", "medication" })
	List<LabResult> findByAnalyteKeyOrderBySampleDateAsc(String analyteKey);

	@EntityGraph(attributePaths = { "labReport", "medication" })
	List<LabResult> findByCategoryOrderBySampleDateDescAnalyteNameAsc(LabResultCategory category);

	@EntityGraph(attributePaths = { "labReport", "medication" })
	List<LabResult> findAllByOrderBySampleDateDescAnalyteNameAsc();
}
