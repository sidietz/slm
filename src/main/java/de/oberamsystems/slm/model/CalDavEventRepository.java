package de.oberamsystems.slm.model;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CalDavEventRepository extends JpaRepository<CalDavEvent, UUID> {

	List<CalDavEvent> findByCalendarId(UUID calendarId);

	Optional<CalDavEvent> findByCalendarIdAndHref(UUID calendarId, String href);

	@Query("SELECT e FROM CalDavEvent e WHERE e.calendar.enabled = true "
			+ "AND e.rrule IS NULL "
			+ "AND e.endTime >= :from AND e.startTime <= :to "
			+ "ORDER BY e.startTime ASC")
	List<CalDavEvent> findNonRecurringInRange(
			@Param("from") OffsetDateTime from,
			@Param("to") OffsetDateTime to);

	@Query("SELECT e FROM CalDavEvent e WHERE e.calendar.enabled = true "
			+ "AND e.rrule IS NOT NULL "
			+ "AND e.startTime <= :to "
			+ "ORDER BY e.startTime ASC")
	List<CalDavEvent> findRecurringUpTo(@Param("to") OffsetDateTime to);

	long countByCalendarId(UUID calendarId);
}
