package de.oberamsystems.slm.model;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CarExpenseAccountMappingRepository extends JpaRepository<CarExpenseAccountMapping, CarExpenseType> {
}
