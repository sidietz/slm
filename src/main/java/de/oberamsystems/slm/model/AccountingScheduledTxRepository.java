package de.oberamsystems.slm.model;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingScheduledTxRepository extends JpaRepository<AccountingScheduledTx, UUID> {

	List<AccountingScheduledTx> findAllByOrderByNextRunDateAsc();

	List<AccountingScheduledTx> findByActiveTrueAndNextRunDateLessThanEqualOrderByNextRunDateAsc(LocalDate date);
}
