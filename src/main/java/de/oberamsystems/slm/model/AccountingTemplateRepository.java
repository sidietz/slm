package de.oberamsystems.slm.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountingTemplateRepository extends JpaRepository<AccountingTemplate, UUID> {

	@Query("SELECT DISTINCT t FROM AccountingTemplate t LEFT JOIN FETCH t.lines l LEFT JOIN FETCH l.account ORDER BY t.name ASC")
	List<AccountingTemplate> findAllWithLinesOrderByNameAsc();

	@Query("SELECT DISTINCT t FROM AccountingTemplate t LEFT JOIN FETCH t.lines l LEFT JOIN FETCH l.account "
			+ "WHERE t.book.id = :bookId ORDER BY t.name ASC")
	List<AccountingTemplate> findByBookIdWithLinesOrderByNameAsc(@Param("bookId") UUID bookId);

	@Query("SELECT t FROM AccountingTemplate t LEFT JOIN FETCH t.lines l LEFT JOIN FETCH l.account WHERE LOWER(t.name) = LOWER(:name)")
	Optional<AccountingTemplate> findByNameIgnoreCaseWithLines(@Param("name") String name);

	@Query("SELECT t FROM AccountingTemplate t LEFT JOIN FETCH t.lines l LEFT JOIN FETCH l.account "
			+ "WHERE t.book.id = :bookId AND LOWER(t.name) = LOWER(:name)")
	Optional<AccountingTemplate> findByBookIdAndNameIgnoreCaseWithLines(@Param("bookId") UUID bookId, @Param("name") String name);
}
