package de.oberamsystems.slm.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface FreelanceSessionRepository extends JpaRepository<FreelanceSession, UUID> {

	List<FreelanceSession> findByEmployer(Employer employer);

	List<FreelanceSession> findByProject(String project);

	List<FreelanceSession> findByBillable(Boolean billable);

	List<FreelanceSession> findAllByOrderByStartDesc();

	Optional<FreelanceSession> findFirstByOrderByStartDesc();
}
