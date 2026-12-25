package de.oberamsystems.slm.model;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LearningPlanTopicRepository extends JpaRepository<LearningPlanTopic, UUID> {

	@EntityGraph(attributePaths = { "lectureNote" })
	List<LearningPlanTopic> findByLearningPlanIdOrderBySortOrderAscCreatedAtAsc(UUID learningPlanId);
}
