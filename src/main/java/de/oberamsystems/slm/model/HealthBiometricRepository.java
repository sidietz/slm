package de.oberamsystems.slm.model;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface HealthBiometricRepository extends JpaRepository<HealthBiometric, UUID> {

	List<HealthBiometric> findAllByOrderByMeasuredAtDesc();

	List<HealthBiometric> findTop60ByOrderByMeasuredAtDesc();
}
