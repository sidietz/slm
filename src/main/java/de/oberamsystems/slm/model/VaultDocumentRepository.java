package de.oberamsystems.slm.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface VaultDocumentRepository extends JpaRepository<VaultDocument, UUID> {

	@EntityGraph(attributePaths = { "contract", "car", "doctor", "course", "human" })
	List<VaultDocument> findAllByOrderByDocumentDateDescCreatedAtDesc();

	@EntityGraph(attributePaths = { "contract", "car", "doctor", "course", "human" })
	List<VaultDocument> findByCategoryOrderByDocumentDateDescCreatedAtDesc(DocumentCategory category);

	@EntityGraph(attributePaths = { "contract", "car", "doctor", "course", "human" })
	List<VaultDocument> findByExpiryDateNotNullOrderByExpiryDateAsc();

	@EntityGraph(attributePaths = { "contract", "car", "doctor", "course", "human" })
	@Query("SELECT d FROM VaultDocument d WHERE d.expiryDate IS NOT NULL AND d.expiryDate <= :cutoff ORDER BY d.expiryDate ASC")
	List<VaultDocument> findExpiringUpTo(@Param("cutoff") LocalDate cutoff);

	Optional<VaultDocument> findFirstBySha256Hash(String sha256Hash);
}
