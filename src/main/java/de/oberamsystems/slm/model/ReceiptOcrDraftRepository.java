package de.oberamsystems.slm.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ReceiptOcrDraftRepository extends JpaRepository<ReceiptOcrDraft, UUID> {

	@EntityGraph(attributePaths = { "vaultDocument", "bookedTransaction" })
	List<ReceiptOcrDraft> findAllByOrderByCreatedAtDesc();

	@EntityGraph(attributePaths = { "vaultDocument", "bookedTransaction" })
	List<ReceiptOcrDraft> findByStatusOrderByCreatedAtDesc(ReceiptDraftStatus status);

	@EntityGraph(attributePaths = { "vaultDocument", "bookedTransaction" })
	Optional<ReceiptOcrDraft> findWithDetailsById(UUID id);
}
