package de.oberamsystems.slm.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountingSplitRepository extends JpaRepository<AccountingSplit, UUID> {

	@Query("SELECT s.account.id, COALESCE(SUM(s.amount), 0) FROM AccountingSplit s GROUP BY s.account.id")
	List<Object[]> sumAmountsByAccount();

	@Query("SELECT s.account.id, COALESCE(SUM(s.amount), 0) FROM AccountingSplit s "
			+ "WHERE s.transaction.book.id = :bookId GROUP BY s.account.id")
	List<Object[]> sumAmountsByAccountForBook(@Param("bookId") UUID bookId);

	@Query("SELECT s.account.id, COALESCE(SUM(s.amount), 0) FROM AccountingSplit s "
			+ "WHERE s.transaction.entryDate BETWEEN :from AND :to GROUP BY s.account.id")
	List<Object[]> sumAmountsByAccountBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

	@Query("SELECT s.account.id, COALESCE(SUM(s.amount), 0) FROM AccountingSplit s "
			+ "WHERE s.transaction.book.id = :bookId AND s.transaction.entryDate BETWEEN :from AND :to GROUP BY s.account.id")
	List<Object[]> sumAmountsByAccountForBookBetween(@Param("bookId") UUID bookId,
			@Param("from") LocalDate from, @Param("to") LocalDate to);

	@Query("SELECT s.account.id, COALESCE(SUM(s.amount), 0) FROM AccountingSplit s "
			+ "WHERE s.transaction.entryDate <= :asOf GROUP BY s.account.id")
	List<Object[]> sumAmountsByAccountUpTo(@Param("asOf") LocalDate asOf);

	@Query("SELECT s.account.id, COALESCE(SUM(s.amount), 0) FROM AccountingSplit s "
			+ "WHERE s.transaction.book.id = :bookId AND s.transaction.entryDate <= :asOf GROUP BY s.account.id")
	List<Object[]> sumAmountsByAccountForBookUpTo(@Param("bookId") UUID bookId, @Param("asOf") LocalDate asOf);

	boolean existsByAccountId(UUID accountId);
}
