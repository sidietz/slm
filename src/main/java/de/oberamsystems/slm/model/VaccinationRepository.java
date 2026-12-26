package de.oberamsystems.slm.model;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface VaccinationRepository extends JpaRepository<Vaccination, UUID> {

	@EntityGraph(attributePaths = { "doctor", "vaultDocument" })
	List<Vaccination> findAllByOrderByAdministeredDateDesc();

	@EntityGraph(attributePaths = { "doctor", "vaultDocument" })
	@Query("SELECT v FROM Vaccination v WHERE v.nextBoosterDate IS NOT NULL AND v.nextBoosterDate <= :cutoff ORDER BY v.nextBoosterDate ASC")
	List<Vaccination> findBoostersDueUpTo(@Param("cutoff") LocalDate cutoff);
}
