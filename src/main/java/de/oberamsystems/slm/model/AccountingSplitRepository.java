package de.oberamsystems.slm.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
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

	List<AccountingSplit> findByTransactionId(UUID transactionId);

	@Query("SELECT s FROM AccountingSplit s "
			+ "JOIN FETCH s.transaction t "
			+ "JOIN FETCH t.book b "
			+ "JOIN FETCH s.account a "
			+ "WHERE a.accountType = :accountType "
			+ "AND s.amount >= :minAmount "
			+ "AND (t.num IS NULL OR t.num NOT LIKE 'CLOSE-%') "
			+ "AND (:includeExcluded = true OR a.excludeFromPurchases = false) "
			+ "ORDER BY t.entryDate DESC, s.id DESC")
	List<AccountingSplit> findSplitsByAccountTypeAboveThreshold(
			@Param("accountType") AccountType accountType,
			@Param("minAmount") BigDecimal minAmount,
			@Param("includeExcluded") boolean includeExcluded);

	@Query("SELECT s FROM AccountingSplit s "
			+ "JOIN FETCH s.transaction t "
			+ "JOIN FETCH t.book b "
			+ "JOIN FETCH s.account a "
			+ "WHERE a.accountType = :accountType "
			+ "AND s.amount >= :minAmount "
			+ "AND (t.num IS NULL OR t.num NOT LIKE 'CLOSE-%') "
			+ "AND (:includeExcluded = true OR a.excludeFromPurchases = false) "
			+ "AND b.id = :bookId "
			+ "ORDER BY t.entryDate DESC, s.id DESC")
	List<AccountingSplit> findSplitsByAccountTypeAboveThresholdForBook(
			@Param("accountType") AccountType accountType,
			@Param("minAmount") BigDecimal minAmount,
			@Param("bookId") UUID bookId,
			@Param("includeExcluded") boolean includeExcluded);

	@Query("SELECT s FROM AccountingSplit s "
			+ "JOIN FETCH s.transaction t "
			+ "JOIN FETCH t.book b "
			+ "JOIN FETCH s.account a "
			+ "WHERE a.accountType = :accountType "
			+ "AND s.amount >= :minAmount "
			+ "AND (t.num IS NULL OR t.num NOT LIKE 'CLOSE-%') "
			+ "AND a.id = :accountId "
			+ "ORDER BY t.entryDate DESC, s.id DESC")
	List<AccountingSplit> findSplitsByAccountTypeAboveThresholdForAccount(
			@Param("accountType") AccountType accountType,
			@Param("minAmount") BigDecimal minAmount,
			@Param("accountId") UUID accountId);

	default List<AccountingSplit> findExpenseSplitsAboveThreshold(
			BigDecimal minAmount,
			@Nullable UUID bookId,
			@Nullable UUID accountId) {
		return findExpenseSplitsAboveThreshold(minAmount, bookId, accountId, false);
	}

	default List<AccountingSplit> findExpenseSplitsAboveThreshold(
			BigDecimal minAmount,
			@Nullable UUID bookId,
			@Nullable UUID accountId,
			boolean includeExcluded) {
		if (accountId != null) {
			return findSplitsByAccountTypeAboveThresholdForAccount(AccountType.EXPENSE, minAmount, accountId);
		}
		if (bookId != null) {
			return findSplitsByAccountTypeAboveThresholdForBook(AccountType.EXPENSE, minAmount, bookId, includeExcluded);
		}
		return findSplitsByAccountTypeAboveThreshold(AccountType.EXPENSE, minAmount, includeExcluded);
	}

	@Query("SELECT s FROM AccountingSplit s "
			+ "JOIN FETCH s.transaction t "
			+ "JOIN FETCH t.book b "
			+ "JOIN FETCH s.account a "
			+ "WHERE LOWER(a.fullName) IN :fullNamesLower "
			+ "AND (t.num IS NULL OR t.num NOT LIKE 'CLOSE-%') "
			+ "ORDER BY t.entryDate DESC, s.id DESC")
	List<AccountingSplit> findSplitsByAccountFullNamesLower(
			@Param("fullNamesLower") Collection<String> fullNamesLower);
}
