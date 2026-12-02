package de.oberamsystems.slm.model;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HumanRepository extends JpaRepository<Human, Long> {

	public Human findFirstByOrderByDaysUntilBirthdayAsc();
	public List<Human> findAllByOrderByDaysUntilBirthdayAsc();
	public List<Human> findByCategory(HumanCategory category);

	@Query("SELECT h FROM Human h ORDER BY LOWER(h.lastname) ASC, LOWER(h.firstname) ASC")
	public List<Human> findAllOrderByLastnameAscFirstnameAsc();

	@Query("SELECT h FROM Human h WHERE h.category = :category ORDER BY LOWER(h.lastname) ASC, LOWER(h.firstname) ASC")
	public List<Human> findByCategoryOrderByLastnameAscFirstnameAsc(@Param("category") HumanCategory category);
}
