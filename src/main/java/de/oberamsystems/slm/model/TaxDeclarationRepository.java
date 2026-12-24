package de.oberamsystems.slm.model;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TaxDeclarationRepository extends JpaRepository<TaxDeclaration, Integer> {

	List<TaxDeclaration> findAllByOrderByTaxYearDesc();
}
