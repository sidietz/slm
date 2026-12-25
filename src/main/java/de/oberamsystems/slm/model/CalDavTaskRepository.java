package de.oberamsystems.slm.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CalDavTaskRepository extends JpaRepository<CalDavTask, UUID> {

	List<CalDavTask> findByCalendarId(UUID calendarId);

	Optional<CalDavTask> findByCalendarIdAndHref(UUID calendarId, String href);

	@Query("SELECT t FROM CalDavTask t WHERE t.calendar.enabled = true "
			+ "ORDER BY CASE WHEN t.status = 'COMPLETED' THEN 1 WHEN t.status = 'CANCELLED' THEN 2 ELSE 0 END ASC, "
			+ "t.dueDate ASC NULLS LAST, "
			+ "CASE WHEN t.priority = 0 THEN 99 ELSE t.priority END ASC, "
			+ "t.summary ASC")
	List<CalDavTask> findAllFromEnabledCalendarsOrdered();

	long countByCalendarId(UUID calendarId);
}
