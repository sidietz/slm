package de.oberamsystems.slm.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CalDavCalendarRepository extends JpaRepository<CalDavCalendar, UUID> {

	Optional<CalDavCalendar> findByHref(String href);

	List<CalDavCalendar> findAllByOrderByDisplayNameAsc();

	List<CalDavCalendar> findByEnabledTrueOrderByDisplayNameAsc();

	List<CalDavCalendar> findByEnabledTrueAndSupportsTasksTrueOrderByDisplayNameAsc();
}
