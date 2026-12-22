package de.oberamsystems.slm.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkingSessionRepository extends JpaRepository<WorkingSession, UUID> {

	List<WorkingSession> findByWorkingContractIdOrderByStartDesc(UUID workingContractId);

	List<WorkingSession> findAllByOrderByStartDesc();

	Optional<WorkingSession> findFirstByOrderByStartDesc();
}
