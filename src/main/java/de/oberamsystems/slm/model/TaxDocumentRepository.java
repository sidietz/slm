package de.oberamsystems.slm.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TaxDocumentRepository extends JpaRepository<TaxDocument, UUID> {

	Optional<TaxDocument> findByTaxItemId(UUID taxItemId);

	List<TaxDocument> findByTaxItemIdIn(List<UUID> taxItemIds);
}
