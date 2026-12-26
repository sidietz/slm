package de.oberamsystems.slm.model;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface JobRepository extends JpaRepository<Job, UUID> {

	List<Job> findByStatusInOrderByCreatedAtAsc(Collection<JobStatus> statuses);

	List<Job> findByQueueNameAndStatusInOrderByCreatedAtAsc(String queueName, Collection<JobStatus> statuses);

	List<Job> findTop30ByOrderByCreatedAtDesc();

	List<Job> findTop30ByJobTypeOrderByCreatedAtDesc(String jobType);

	List<Job> findTop30ByQueueNameOrderByCreatedAtDesc(String queueName);

	long countByStatusIn(Collection<JobStatus> statuses);
}
