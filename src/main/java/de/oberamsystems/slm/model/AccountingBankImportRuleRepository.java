package de.oberamsystems.slm.model;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingBankImportRuleRepository extends JpaRepository<AccountingBankImportRule, UUID> {

	List<AccountingBankImportRule> findAllByOrderByPriorityAscNameAsc();

	List<AccountingBankImportRule> findByActiveTrueOrderByPriorityAscNameAsc();
}
