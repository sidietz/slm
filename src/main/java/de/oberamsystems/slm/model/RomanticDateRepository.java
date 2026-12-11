package de.oberamsystems.slm.model;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RomanticDateRepository extends JpaRepository<RomanticDate, UUID> {

	List<RomanticDate> findAllByOrderByStartDesc();

	List<RomanticDate> findByHumanIdOrderByStartDesc(Long humanId);

	@Query("SELECT DISTINCT EXTRACT(YEAR FROM d.start) FROM RomanticDate d WHERE d.start IS NOT NULL ORDER BY EXTRACT(YEAR FROM d.start) DESC")
	List<Integer> findDistinctYears();
}
