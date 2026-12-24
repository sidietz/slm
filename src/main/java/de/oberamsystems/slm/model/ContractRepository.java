package de.oberamsystems.slm.model;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ContractRepository extends JpaRepository<Contract, Long> {

	List<Contract> findByIsActiveTrueAndAccountingTemplateIdIn(Collection<UUID> templateIds);
}
