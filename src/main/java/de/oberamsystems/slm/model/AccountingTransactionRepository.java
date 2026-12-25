package de.oberamsystems.slm.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountingTransactionRepository extends JpaRepository<AccountingTransaction, UUID> {

	List<AccountingTransaction> findAllByOrderByEntryDateDescCreatedAtDesc();

	@Query("SELECT DISTINCT t FROM AccountingTransaction t JOIN FETCH t.splits s JOIN FETCH s.account ORDER BY t.entryDate DESC, t.createdAt DESC")
	List<AccountingTransaction> findAllWithSplitsOrderByEntryDateDesc();

	@Query("SELECT DISTINCT t FROM AccountingTransaction t JOIN FETCH t.splits s JOIN FETCH s.account "
			+ "WHERE t.book.id = :bookId ORDER BY t.entryDate DESC, t.createdAt DESC")
	List<AccountingTransaction> findByBookIdWithSplitsOrderByEntryDateDesc(@Param("bookId") UUID bookId);

	long countByBookId(UUID bookId);

	Optional<AccountingTransaction> findFirstByBookIdAndNum(UUID bookId, String num);

	@Query("SELECT DISTINCT t FROM AccountingTransaction t JOIN FETCH t.splits s JOIN FETCH s.account "
			+ "WHERE t.id IN (SELECT sp.transaction.id FROM AccountingSplit sp WHERE sp.account.id = :accountId) "
			+ "ORDER BY t.entryDate ASC, t.createdAt ASC")
	List<AccountingTransaction> findByAccountIdOrderByEntryDateAsc(@Param("accountId") UUID accountId);

	@Query("SELECT DISTINCT t FROM AccountingTransaction t JOIN FETCH t.splits s JOIN FETCH s.account "
			+ "WHERE t.entryDate BETWEEN :from AND :to ORDER BY t.entryDate DESC, t.createdAt DESC")
	List<AccountingTransaction> findByEntryDateBetweenOrderByEntryDateDesc(@Param("from") LocalDate from,
			@Param("to") LocalDate to);
}
