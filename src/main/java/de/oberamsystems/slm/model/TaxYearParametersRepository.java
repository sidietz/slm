package de.oberamsystems.slm.model;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TaxYearParametersRepository extends JpaRepository<TaxYearParameters, Integer> {

	List<TaxYearParameters> findAllByOrderByTaxYearDesc();

	Optional<TaxYearParameters> findTopByOrderByTaxYearDesc();
}
