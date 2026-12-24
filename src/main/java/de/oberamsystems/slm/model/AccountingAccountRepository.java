package de.oberamsystems.slm.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountingAccountRepository extends JpaRepository<AccountingAccount, UUID> {

	@Query("SELECT a FROM AccountingAccount a WHERE LOWER(a.fullName) = LOWER(:fullName)")
	Optional<AccountingAccount> findByFullNameIgnoreCase(@Param("fullName") String fullName);

	@Query("SELECT a FROM AccountingAccount a WHERE LOWER(a.fullName) = LOWER(:fullName)")
	List<AccountingAccount> findAllByFullNameIgnoreCase(@Param("fullName") String fullName);

	@Query("SELECT a FROM AccountingAccount a WHERE a.book.id = :bookId AND LOWER(a.fullName) = LOWER(:fullName)")
	Optional<AccountingAccount> findByBookIdAndFullNameIgnoreCase(@Param("bookId") UUID bookId, @Param("fullName") String fullName);

	List<AccountingAccount> findAllByOrderByFullNameAsc();

	List<AccountingAccount> findByBookIdOrderByFullNameAsc(UUID bookId);

	List<AccountingAccount> findByPlaceholderFalseOrderByFullNameAsc();

	List<AccountingAccount> findByBookIdAndPlaceholderFalseOrderByFullNameAsc(UUID bookId);

	long countByBookId(UUID bookId);

	boolean existsByParentId(UUID parentId);
}
