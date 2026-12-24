package de.oberamsystems.slm.model;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface GiftRepository extends JpaRepository<Gift, UUID> {

	@Query("SELECT g FROM Gift g ORDER BY g.occasionYear DESC NULLS LAST, g.occasionDate DESC NULLS LAST, g.createdAt DESC")
	List<Gift> findAllOrdered();

	@Query("SELECT DISTINCT g.occasionYear FROM Gift g WHERE g.occasionYear IS NOT NULL ORDER BY g.occasionYear DESC")
	List<Integer> findDistinctOccasionYears();

	List<Gift> findByHumanIdOrderByOccasionYearDescOccasionDateDesc(Long humanId);

	List<Gift> findByOccasionAndOccasionYear(GiftOccasion occasion, Integer occasionYear);

	boolean existsByAccountingTransactionId(UUID transactionId);

	@Query("SELECT g.accountingTransaction.id FROM Gift g WHERE g.accountingTransaction IS NOT NULL")
	Set<UUID> findLinkedAccountingTransactionIds();
}
