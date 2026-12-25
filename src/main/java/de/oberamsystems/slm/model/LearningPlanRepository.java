package de.oberamsystems.slm.model;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface LearningPlanRepository extends JpaRepository<LearningPlan, UUID> {

	@EntityGraph(attributePaths = { "course", "topics" })
	@Query("SELECT DISTINCT lp FROM LearningPlan lp ORDER BY lp.targetDate ASC NULLS LAST, lp.title ASC")
	List<LearningPlan> findAllOrderedWithDetails();

	@EntityGraph(attributePaths = { "course", "topics" })
	List<LearningPlan> findByCourseIdOrderByLastUpdatedDesc(Long courseId);
}
