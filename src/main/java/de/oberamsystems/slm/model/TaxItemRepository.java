package de.oberamsystems.slm.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TaxItemRepository extends JpaRepository<TaxItem, UUID> {

	List<TaxItem> findByTaxYearOrderByEntryDateDesc(int taxYear);

	List<TaxItem> findByTaxYearAndDirectionOrderByEntryDateDesc(int taxYear, TaxItemDirection direction);

	Optional<TaxItem> findByAccountingSplitId(UUID accountingSplitId);

	@Query("SELECT DISTINCT t.taxYear FROM TaxItem t ORDER BY t.taxYear DESC")
	List<Integer> findDistinctTaxYears();
}
