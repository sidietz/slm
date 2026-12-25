package de.oberamsystems.slm.model;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LearningPlanGenerationJobRepository extends JpaRepository<LearningPlanGenerationJob, UUID> {

	@EntityGraph(attributePaths = { "course", "resultPlan" })
	Optional<LearningPlanGenerationJob> findWithDetailsById(UUID id);

	@EntityGraph(attributePaths = { "course", "resultPlan" })
	List<LearningPlanGenerationJob> findByStatusInOrderByCreatedAtAsc(Collection<LearningPlanJobStatus> statuses);

	@EntityGraph(attributePaths = { "course", "resultPlan" })
	List<LearningPlanGenerationJob> findTop15ByOrderByCreatedAtDesc();

	@EntityGraph(attributePaths = { "course", "resultPlan" })
	List<LearningPlanGenerationJob> findTop10ByCourseIdOrderByCreatedAtDesc(Long courseId);
}
