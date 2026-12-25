package de.oberamsystems.slm.service;

import java.io.StringReader;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.Temporal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.config.TimeZoneConfig;
import net.fortuna.ical4j.data.CalendarBuilder;
import net.fortuna.ical4j.data.UnfoldingReader;
import net.fortuna.ical4j.model.Calendar;
import net.fortuna.ical4j.model.Component;
import net.fortuna.ical4j.model.Parameter;
import net.fortuna.ical4j.model.Period;
import net.fortuna.ical4j.model.Property;
import net.fortuna.ical4j.model.component.VEvent;
import net.fortuna.ical4j.model.component.VToDo;
import net.fortuna.ical4j.model.property.Categories;
import net.fortuna.ical4j.model.property.Completed;
import net.fortuna.ical4j.model.property.Created;
import net.fortuna.ical4j.model.property.Description;
import net.fortuna.ical4j.model.property.DtStamp;
import net.fortuna.ical4j.model.property.Due;
import net.fortuna.ical4j.model.property.LastModified;
import net.fortuna.ical4j.model.property.PercentComplete;
import net.fortuna.ical4j.model.property.Priority;
import net.fortuna.ical4j.model.property.ProdId;
import net.fortuna.ical4j.model.property.RelatedTo;
import net.fortuna.ical4j.model.property.Status;
import net.fortuna.ical4j.model.property.Summary;
import net.fortuna.ical4j.model.property.Uid;
import net.fortuna.ical4j.model.property.immutable.ImmutableCalScale;
import net.fortuna.ical4j.model.property.immutable.ImmutableVersion;

@Service
public class CalDavIcalService {

	private static final Logger log = LoggerFactory.getLogger(CalDavIcalService.class);

	public record ParsedEvent(
			String uid,
			String summary,
			@Nullable String description,
			@Nullable String location,
			OffsetDateTime startTime,
			OffsetDateTime endTime,
			boolean allDay,
			@Nullable String rrule,
			@Nullable String status,
			@Nullable String categories) {
	}

	public record ParsedTask(
			String uid,
			String summary,
			@Nullable String description,
			String status,
			short priority,
			short percentComplete,
			@Nullable OffsetDateTime dueDate,
			@Nullable OffsetDateTime startDate,
			@Nullable OffsetDateTime completedAt,
			@Nullable String categories,
			@Nullable String parentUid) {
	}

	public record ExpandedOccurrence(
			OffsetDateTime startTime,
			OffsetDateTime endTime) {
	}

	public Optional<ParsedEvent> parseEvent(String rawIcal) {
		try {
			Calendar cal = buildCalendar(rawIcal);
			List<VEvent> events = cal.getComponents(Component.VEVENT);
			if (events.isEmpty()) {
				return Optional.empty();
			}
			// Prefer the master VEVENT (without RECURRENCE-ID), else first
			VEvent ev = events.stream()
					.filter(e -> e.getProperty("RECURRENCE-ID").isEmpty())
					.findFirst()
					.orElse(events.getFirst());

			ZoneId zone = TimeZoneConfig.getZoneId();
			var startOpt = ev.getStartDate();
			if (startOpt.isEmpty() || startOpt.get().getDate() == null) {
				return Optional.empty();
			}
			Temporal startTemp = startOpt.get().getDate();
			boolean allDay = startTemp instanceof LocalDate;
			OffsetDateTime startTime = toOffsetDateTime(startTemp, zone);

			OffsetDateTime endTime;
			var endOpt = ev.getEndDate(true);
			if (endOpt.isPresent() && endOpt.get().getDate() != null) {
				endTime = toOffsetDateTime(endOpt.get().getDate(), zone);
			} else {
				endTime = allDay ? startTime.plusDays(1) : startTime.plusHours(1);
			}
			if (endTime.isBefore(startTime)) {
				endTime = startTime;
			}

			String uid = ev.getProperty(Property.UID).map(Property::getValue).orElse("");
			String summary = ev.getSummary() != null && ev.getSummary().getValue() != null
					? ev.getSummary().getValue().trim()
					: "(Untitled)";
			String description = ev.getDescription() != null ? trimToNull(ev.getDescription().getValue()) : null;
			String location = ev.getLocation() != null ? trimToNull(ev.getLocation().getValue()) : null;
			String rrule = ev.getProperty(Property.RRULE).map(Property::getValue).map(CalDavIcalService::trimToNull).orElse(null);
			String status = ev.getStatus() != null ? trimToNull(ev.getStatus().getValue()) : null;
			String categories = extractCategories(ev.getCategories());

			return Optional.of(new ParsedEvent(
					uid, summary, description, location, startTime, endTime, allDay, rrule, status, categories));
		} catch (Exception ex) {
			log.warn("Failed to parse VEVENT iCalendar payload: {}", ex.getMessage());
			return Optional.empty();
		}
	}

	public List<ExpandedOccurrence> expandEventOccurrences(
			String rawIcal,
			OffsetDateTime windowStart,
			OffsetDateTime windowEnd) {
		List<ExpandedOccurrence> result = new ArrayList<>();
		String eventUid = "";
		String eventSummary = "";
		try {
			Calendar cal = buildCalendar(rawIcal);
			List<VEvent> events = cal.getComponents(Component.VEVENT);
			if (events.isEmpty()) {
				return result;
			}
			VEvent master = events.stream()
					.filter(e -> e.getProperty("RECURRENCE-ID").isEmpty())
					.findFirst()
					.orElse(events.getFirst());
			eventUid = master.getProperty(Property.UID).map(Property::getValue).orElse("");
			eventSummary = master.getSummary() != null && master.getSummary().getValue() != null
					? master.getSummary().getValue().trim()
					: "";

			ZoneId zone = TimeZoneConfig.getZoneId();
			var startOpt = master.getStartDate();
			if (startOpt.isEmpty() || startOpt.get().getDate() == null) {
				return result;
			}
			Temporal startTemp = startOpt.get().getDate();
			boolean isAllDay = startTemp instanceof LocalDate;

			Period<? extends Temporal> period = isAllDay
					? new Period<>(windowStart.atZoneSameInstant(zone).toLocalDate(),
							windowEnd.atZoneSameInstant(zone).toLocalDate().plusDays(1))
					: new Period<>(windowStart.atZoneSameInstant(zone),
							windowEnd.atZoneSameInstant(zone));

			Set<Period<Temporal>> occurrences = master.calculateRecurrenceSet(period);
			for (Period<Temporal> occ : occurrences) {
				if (occ.getStart() == null) {
					continue;
				}
				OffsetDateTime s = toOffsetDateTime(occ.getStart(), zone);
				OffsetDateTime e = occ.getEnd() != null
						? toOffsetDateTime(occ.getEnd(), zone)
						: (isAllDay ? s.plusDays(1) : s.plusHours(1));
				if (!e.isBefore(windowStart) && !s.isAfter(windowEnd)) {
					result.add(new ExpandedOccurrence(s, e));
				}
			}
			result.sort(Comparator.comparing(ExpandedOccurrence::startTime));
		} catch (Exception ex) {
			log.warn("Failed to expand RRULE occurrences for event uid='{}' summary='{}': {}",
					eventUid, eventSummary, ex.getMessage());
			log.debug("RRULE expansion stack trace for uid='{}'", eventUid, ex);
		}
		return result;
	}

	public Optional<ParsedTask> parseTask(String rawIcal) {
		try {
			Calendar cal = buildCalendar(rawIcal);
			List<VToDo> todos = cal.getComponents(Component.VTODO);
			if (todos.isEmpty()) {
				return Optional.empty();
			}
			VToDo todo = todos.getFirst();
			ZoneId zone = TimeZoneConfig.getZoneId();

			String uid = todo.getProperty(Property.UID).map(Property::getValue).orElse("");
			String summary = todo.getSummary() != null && todo.getSummary().getValue() != null
					? todo.getSummary().getValue().trim()
					: "(Untitled task)";
			String description = todo.getDescription() != null ? trimToNull(todo.getDescription().getValue()) : null;
			String status = todo.getStatus() != null && todo.getStatus().getValue() != null
					&& !todo.getStatus().getValue().isBlank()
					? todo.getStatus().getValue().trim().toUpperCase(java.util.Locale.ROOT)
					: "NEEDS-ACTION";

			short priority = 0;
			if (todo.getPriority() != null) {
				priority = (short) Math.max(0, Math.min(9, todo.getPriority().getLevel()));
			}
			short percentComplete = 0;
			if (todo.getPercentComplete() != null) {
				percentComplete = (short) Math.max(0, Math.min(100, todo.getPercentComplete().getPercentage()));
			} else if ("COMPLETED".equals(status)) {
				percentComplete = 100;
			}

			OffsetDateTime dueDate = todo.getDue()
					.map(d -> d.getDate() != null ? toOffsetDateTime(d.getDate(), zone) : null)
					.orElse(null);
			OffsetDateTime startDate = todo.getStartDate()
					.map(s -> s.getDate() != null ? toOffsetDateTime(s.getDate(), zone) : null)
					.orElse(null);
			OffsetDateTime completedAt = todo.getDateCompleted()
					.map(c -> c.getDate() != null ? toOffsetDateTime(c.getDate(), zone) : null)
					.orElse(null);
			String categories = extractCategories(todo.getCategories());
			String parentUid = extractParentUid(todo);

			return Optional.of(new ParsedTask(
					uid, summary, description, status, priority, percentComplete,
					dueDate, startDate, completedAt, categories, parentUid));
		} catch (Exception ex) {
			log.warn("Failed to parse VTODO iCalendar payload: {}", ex.getMessage());
			return Optional.empty();
		}
	}

	public String buildNewTaskIcal(
			String uid,
			String summary,
			@Nullable String description,
			@Nullable LocalDate dueDate,
			int priority) {
		return buildNewTaskIcal(uid, summary, description, dueDate, priority, null);
	}

	public String buildNewTaskIcal(
			String uid,
			String summary,
			@Nullable String description,
			@Nullable LocalDate dueDate,
			int priority,
			@Nullable String parentUid) {
		Instant now = Instant.now();
		VToDo todo = new VToDo();
		todo.replace(new Uid(uid));
		todo.replace(new DtStamp(now));
		todo.replace(new Created(now));
		todo.replace(new LastModified(now));
		todo.replace(new Summary(summary.trim()));
		todo.replace(new Status("NEEDS-ACTION"));
		todo.replace(new PercentComplete(0));
		int clampedPriority = Math.max(0, Math.min(9, priority));
		if (clampedPriority > 0) {
			todo.replace(new Priority(clampedPriority));
		}
		if (description != null && !description.isBlank()) {
			todo.replace(new Description(description.trim()));
		}
		if (dueDate != null) {
			todo.replace(new Due<>(dueDate));
		}
		if (parentUid != null && !parentUid.isBlank()) {
			todo.replace(new RelatedTo(parentUid.trim()));
		}

		Calendar cal = new Calendar();
		cal.add(new ProdId("-//Simon's Life Manager//SLM CalDAV//EN"));
		cal.add(ImmutableVersion.VERSION_2_0);
		cal.add(ImmutableCalScale.GREGORIAN);
		cal.add(todo);
		return cal.toString();
	}

	public String updateTaskCompletionInIcal(
			@Nullable String existingRawIcal,
			String fallbackUid,
			String fallbackSummary,
			@Nullable String fallbackDescription,
			@Nullable LocalDate fallbackDueDate,
			int fallbackPriority,
			boolean markCompleted) {
		Calendar cal;
		VToDo todo;
		if (existingRawIcal != null && !existingRawIcal.isBlank()) {
			try {
				cal = buildCalendar(existingRawIcal);
				List<VToDo> todos = cal.getComponents(Component.VTODO);
				if (!todos.isEmpty()) {
					todo = todos.getFirst();
				} else {
					String fresh = buildNewTaskIcal(
							fallbackUid, fallbackSummary, fallbackDescription, fallbackDueDate, fallbackPriority);
					cal = buildCalendar(fresh);
					todo = (VToDo) cal.getComponents(Component.VTODO).getFirst();
				}
			} catch (Exception ex) {
				String fresh = buildNewTaskIcal(
						fallbackUid, fallbackSummary, fallbackDescription, fallbackDueDate, fallbackPriority);
				cal = buildCalendarUnchecked(fresh);
				todo = (VToDo) cal.getComponents(Component.VTODO).getFirst();
			}
		} else {
			String fresh = buildNewTaskIcal(
					fallbackUid, fallbackSummary, fallbackDescription, fallbackDueDate, fallbackPriority);
			cal = buildCalendarUnchecked(fresh);
			todo = (VToDo) cal.getComponents(Component.VTODO).getFirst();
		}

		Instant now = Instant.now();
		todo.replace(new DtStamp(now));
		todo.replace(new LastModified(now));
		if (markCompleted) {
			todo.replace(new Status("COMPLETED"));
			todo.replace(new PercentComplete(100));
			todo.replace(new Completed(now));
		} else {
			todo.replace(new Status("NEEDS-ACTION"));
			todo.replace(new PercentComplete(0));
			todo.removeAll(Property.COMPLETED);
		}
		return cal.toString();
	}

	private static Calendar buildCalendar(String rawIcal) throws Exception {
		String normalized = normalizeIcalLineEndings(rawIcal);
		CalendarBuilder builder = new CalendarBuilder();
		return builder.build(new UnfoldingReader(new StringReader(normalized), true));
	}

	private static String normalizeIcalLineEndings(String rawIcal) {
		return rawIcal.replace("\r\n", "\n").replace("\r", "\n").replace("\n", "\r\n");
	}

	private static Calendar buildCalendarUnchecked(String rawIcal) {
		try {
			return buildCalendar(rawIcal);
		} catch (Exception ex) {
			throw new IllegalStateException("Failed to build generated iCalendar: " + ex.getMessage(), ex);
		}
	}

	private static OffsetDateTime toOffsetDateTime(Temporal temporal, ZoneId defaultZone) {
		if (temporal instanceof OffsetDateTime odt) {
			return odt.atZoneSameInstant(defaultZone).toOffsetDateTime();
		}
		if (temporal instanceof ZonedDateTime zdt) {
			return zdt.withZoneSameInstant(defaultZone).toOffsetDateTime();
		}
		if (temporal instanceof Instant inst) {
			return inst.atZone(defaultZone).toOffsetDateTime();
		}
		if (temporal instanceof LocalDateTime ldt) {
			return ldt.atZone(defaultZone).toOffsetDateTime();
		}
		if (temporal instanceof LocalDate ld) {
			return ld.atStartOfDay(defaultZone).toOffsetDateTime();
		}
		return Instant.from(temporal).atOffset(ZoneOffset.UTC).atZoneSameInstant(defaultZone).toOffsetDateTime();
	}

	private static @Nullable String extractParentUid(VToDo todo) {
		List<Property> relatedProps = todo.getProperties(Property.RELATED_TO);
		for (Property prop : relatedProps) {
			String reltype = prop.getParameter(Parameter.RELTYPE)
					.map(Parameter::getValue)
					.orElse("PARENT");
			if ("PARENT".equalsIgnoreCase(reltype.trim())) {
				String val = trimToNull(prop.getValue());
				if (val != null) {
					return val;
				}
			}
		}
		return null;
	}

	private static @Nullable String extractCategories(List<Categories> categoriesList) {
		if (categoriesList == null || categoriesList.isEmpty()) {
			return null;
		}
		String joined = categoriesList.stream()
				.map(Property::getValue)
				.filter(v -> v != null && !v.isBlank())
				.map(String::trim)
				.collect(Collectors.joining(", "));
		return joined.isEmpty() ? null : joined;
	}

	private static @Nullable String trimToNull(@Nullable String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}
}
