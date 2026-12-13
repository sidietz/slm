package de.oberamsystems.slm.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingBookRepository extends JpaRepository<AccountingBook, UUID> {

	Optional<AccountingBook> findByFiscalYear(int fiscalYear);

	List<AccountingBook> findAllByOrderByFiscalYearDesc();

	Optional<AccountingBook> findFirstByClosedFalseOrderByFiscalYearDesc();

	Optional<AccountingBook> findFirstByOrderByFiscalYearDesc();
}
