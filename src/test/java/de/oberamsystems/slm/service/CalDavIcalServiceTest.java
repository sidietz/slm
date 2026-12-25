package de.oberamsystems.slm.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;

import de.oberamsystems.slm.config.CalDavProperties;
import de.oberamsystems.slm.service.CalDavIcalService.ExpandedOccurrence;
import de.oberamsystems.slm.service.CalDavIcalService.ParsedEvent;
import de.oberamsystems.slm.service.CalDavIcalService.ParsedTask;

class CalDavIcalServiceTest {

	private final CalDavIcalService service = new CalDavIcalService();

	@Test
	void parsesTimedAndAllDayEventsAndExpandsRruleWithExdate() {
		String recurringIcal = """
				BEGIN:VCALENDAR
				VERSION:2.0
				PRODID:-//Nextcloud//CalDAV//EN
				BEGIN:VEVENT
				UID:weekly-standup@nextcloud
				DTSTAMP:20260101T080000Z
				DTSTART;TZID=Europe/Berlin:20260105T090000
				DTEND;TZID=Europe/Berlin:20260105T093000
				RRULE:FREQ=WEEKLY;COUNT=4
				EXDATE;TZID=Europe/Berlin:20260112T090000
				SUMMARY:Weekly Standup
				LOCATION:Jitsi Room
				DESCRIPTION:Sync on sprint tasks
				CATEGORIES:Work,Team
				END:VEVENT
				END:VCALENDAR
				""";

		ParsedEvent parsed = service.parseEvent(recurringIcal).orElseThrow();
		assertEquals("weekly-standup@nextcloud", parsed.uid());
		assertEquals("Weekly Standup", parsed.summary());
		assertEquals("Jitsi Room", parsed.location());
		assertFalse(parsed.allDay());
		assertNotNull(parsed.rrule());
		assertTrue(parsed.rrule().contains("FREQ=WEEKLY"));

		// Expand Jan 1 to Jan 31 -> 4 occurrences minus 1 EXDATE (Jan 12) = 3 occurrences
		List<ExpandedOccurrence> occurrences = service.expandEventOccurrences(
				recurringIcal,
				OffsetDateTime.of(2026, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC),
				OffsetDateTime.of(2026, 1, 31, 23, 59, 0, 0, ZoneOffset.UTC));
		assertEquals(3, occurrences.size());
		assertEquals(LocalDate.of(2026, 1, 5), occurrences.get(0).startTime().toLocalDate());
		assertEquals(LocalDate.of(2026, 1, 19), occurrences.get(1).startTime().toLocalDate());
		assertEquals(LocalDate.of(2026, 1, 26), occurrences.get(2).startTime().toLocalDate());

		String allDayIcal = """
				BEGIN:VCALENDAR
				VERSION:2.0
				PRODID:-//Nextcloud//CalDAV//EN
				BEGIN:VEVENT
				UID:holiday@nextcloud
				DTSTAMP:20260101T080000Z
				DTSTART;VALUE=DATE:20260501
				DTEND;VALUE=DATE:20260502
				SUMMARY:Labor Day
				END:VEVENT
				END:VCALENDAR
				""";
		ParsedEvent allDay = service.parseEvent(allDayIcal).orElseThrow();
		assertTrue(allDay.allDay());
		assertEquals("Labor Day", allDay.summary());
	}

	@Test
	void parsesBuildsAndLosslesslyTogglesVtodo() {
		String existingVtodo = """
				BEGIN:VCALENDAR
				VERSION:2.0
				PRODID:-//Nextcloud Tasks//EN
				BEGIN:VTODO
				UID:task-42@nextcloud
				DTSTAMP:20260101T100000Z
				SUMMARY:Renew Passport
				DESCRIPTION:Bring biometric photo
				PRIORITY:1
				STATUS:NEEDS-ACTION
				PERCENT-COMPLETE:0
				DUE;VALUE=DATE:20260315
				RELATED-TO:parent-task-1@nextcloud
				X-NEXTCLOUD-CUSTOM:keep-me
				END:VTODO
				END:VCALENDAR
				""";

		ParsedTask parsed = service.parseTask(existingVtodo).orElseThrow();
		assertEquals("task-42@nextcloud", parsed.uid());
		assertEquals("Renew Passport", parsed.summary());
		assertEquals((short) 1, parsed.priority());
		assertEquals("NEEDS-ACTION", parsed.status());
		assertEquals("parent-task-1@nextcloud", parsed.parentUid());
		assertNotNull(parsed.dueDate());
		assertNull(parsed.completedAt());

		// Toggle to COMPLETED -> preserves RELATED-TO and X-NEXTCLOUD-CUSTOM
		String completedIcal = service.updateTaskCompletionInIcal(
				existingVtodo, parsed.uid(), parsed.summary(), parsed.description(), null, parsed.priority(), true);
		assertTrue(completedIcal.contains("X-NEXTCLOUD-CUSTOM:keep-me"));
		assertTrue(completedIcal.contains("RELATED-TO:parent-task-1@nextcloud"));
		ParsedTask completedTask = service.parseTask(completedIcal).orElseThrow();
		assertEquals("COMPLETED", completedTask.status());
		assertEquals((short) 100, completedTask.percentComplete());
		assertNotNull(completedTask.completedAt());

		// Toggle back to NEEDS-ACTION -> removes COMPLETED
		String reopenedIcal = service.updateTaskCompletionInIcal(
				completedIcal, parsed.uid(), parsed.summary(), parsed.description(), null, parsed.priority(), false);
		ParsedTask reopened = service.parseTask(reopenedIcal).orElseThrow();
		assertEquals("NEEDS-ACTION", reopened.status());
		assertEquals((short) 0, reopened.percentComplete());
		assertNull(reopened.completedAt());

		// Build brand-new VTODO with parentUid (1-level subtask)
		String createdSub = service.buildNewTaskIcal(
				"sub-uid-1", "ABC Nord anrufen", null, LocalDate.of(2026, 12, 26), 1, "anrufe-parent-uid");
		assertTrue(createdSub.contains("RELATED-TO:anrufe-parent-uid"));
		ParsedTask createdSubParsed = service.parseTask(createdSub).orElseThrow();
		assertEquals("sub-uid-1", createdSubParsed.uid());
		assertEquals("ABC Nord anrufen", createdSubParsed.summary());
		assertEquals("anrufe-parent-uid", createdSubParsed.parentUid());

		// Ignore RELTYPE=SIBLING when extracting parentUid, pick RELTYPE=PARENT
		String multiRelIcal = """
				BEGIN:VCALENDAR
				VERSION:2.0
				PRODID:-//Nextcloud//EN
				BEGIN:VTODO
				UID:multi-rel-1
				SUMMARY:Waßer anrufen
				STATUS:NEEDS-ACTION
				RELATED-TO;RELTYPE=SIBLING:other-sibling-uid
				RELATED-TO;RELTYPE=PARENT:anrufe-parent-uid
				END:VTODO
				END:VCALENDAR
				""";
		ParsedTask multiRel = service.parseTask(multiRelIcal).orElseThrow();
		assertEquals("anrufe-parent-uid", multiRel.parentUid());
	}

	@Test
	void normalizesNextcloudCalDavBaseUrls() {
		CalDavProperties props = new CalDavProperties();
		props.setUsername("simon");

		props.setBaseUrl("http://192.168.168.61/nextcloud/remote.php/dav");
		assertEquals("http://192.168.168.61/nextcloud/remote.php/dav/calendars/simon/", props.resolveCalendarHomeUrl());

		props.setBaseUrl("http://192.168.168.61/nextcloud/remote.php/dav/");
		assertEquals("http://192.168.168.61/nextcloud/remote.php/dav/calendars/simon/", props.resolveCalendarHomeUrl());

		props.setBaseUrl("http://192.168.168.61/nextcloud");
		assertEquals("http://192.168.168.61/nextcloud/remote.php/dav/calendars/simon/", props.resolveCalendarHomeUrl());

		props.setBaseUrl("https://cloud.example.com");
		assertEquals("https://cloud.example.com/remote.php/dav/calendars/simon/", props.resolveCalendarHomeUrl());

		props.setBaseUrl("http://192.168.168.61/nextcloud/remote.php/dav/calendars/simon/");
		assertEquals("http://192.168.168.61/nextcloud/remote.php/dav/calendars/simon/", props.resolveCalendarHomeUrl());
		assertTrue(props.isDirectCalendarHomeUrl());
	}

	@Test
	void unfoldsLfOnlyFoldedExdateAndDescriptionLines() {
		// Reproduces XML 1.0 §2.11 CRLF->LF normalization of a DAVx5 75-octet folded EXDATE and DESCRIPTION
		String lfFoldedIcal = "BEGIN:VCALENDAR\n"
				+ "VERSION:2.0\n"
				+ "PRODID:DAVx5/4.5.12-ose ical4j/4.2.5\n"
				+ "BEGIN:VEVENT\n"
				+ "DTSTAMP:20260614T101118Z\n"
				+ "UID:a6ae4a6a-1b85-4ded-a16d-f9e37ecdc407\n"
				+ "SUMMARY:Systemplanung und IT-Sicherheit\n"
				+ "DESCRIPTION:Long folded description line that wraps across a newline\n"
				+ "  and continues cleanly here\n"
				+ "DTSTART;TZID=Europe/Berlin:20260409T141500\n"
				+ "DTEND;TZID=Europe/Berlin:20260409T154500\n"
				+ "RRULE:FREQ=WEEKLY;WKST=MO;UNTIL=20260508T121500Z;BYDAY=TH\n"
				+ "EXDATE;TZID=Europe/Berlin:20260514T141500,20260625T141500,20260618T141500,2\n"
				+ " 0260423T141500\n"
				+ "END:VEVENT\n"
				+ "END:VCALENDAR\n";

		ParsedEvent parsed = service.parseEvent(lfFoldedIcal).orElseThrow();
		assertEquals("a6ae4a6a-1b85-4ded-a16d-f9e37ecdc407", parsed.uid());
		assertEquals(
				"Long folded description line that wraps across a newline and continues cleanly here",
				parsed.description());

		// Thursdays in window Apr 1..May 10: Apr 9, Apr 16, Apr 23 (EXDATE!), Apr 30, May 7 -> 4 occurrences
		List<ExpandedOccurrence> occurrences = service.expandEventOccurrences(
				lfFoldedIcal,
				OffsetDateTime.of(2026, 4, 1, 0, 0, 0, 0, ZoneOffset.UTC),
				OffsetDateTime.of(2026, 5, 10, 23, 59, 0, 0, ZoneOffset.UTC));
		assertEquals(4, occurrences.size());
		List<LocalDate> dates = occurrences.stream().map(o -> o.startTime().toLocalDate()).toList();
		assertTrue(dates.contains(LocalDate.of(2026, 4, 9)));
		assertTrue(dates.contains(LocalDate.of(2026, 4, 16)));
		assertFalse(dates.contains(LocalDate.of(2026, 4, 23)));
		assertTrue(dates.contains(LocalDate.of(2026, 4, 30)));
		assertTrue(dates.contains(LocalDate.of(2026, 5, 7)));
	}

	@Test
	void calDavClientRestoresCrlfInsideParsedCalendarData() {
		CalDavClient client = new CalDavClient(new CalDavProperties());
		String xml = """
				<?xml version="1.0" encoding="utf-8"?>
				<d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
				  <d:response>
				    <d:href>/nextcloud/remote.php/dav/calendars/simon/personal/ev1.ics</d:href>
				    <d:propstat>
				      <d:prop>
				        <d:getetag>"abc123"</d:getetag>
				        <c:calendar-data>BEGIN:VCALENDAR&#13;
				VERSION:2.0&#13;
				BEGIN:VEVENT&#13;
				UID:ev1&#13;
				EXDATE;TZID=Europe/Berlin:20260514T141500,2&#13;
				 0260423T141500&#13;
				END:VEVENT&#13;
				END:VCALENDAR</c:calendar-data>
				      </d:prop>
				      <d:status>HTTP/1.1 200 OK</d:status>
				    </d:propstat>
				  </d:response>
				</d:multistatus>
				""";

		var objects = client.parseCalendarObjects(xml);
		assertEquals(1, objects.size());
		String raw = objects.getFirst().rawIcal();
		assertTrue(raw.contains("\r\n"), "Expected CRLF line endings to be restored");
		assertTrue(raw.contains("20260514T141500,2\r\n 0260423T141500\r\n"));
	}

	@Test
	void appliesRecurrenceIdOverridesForResizedMovedAndCancelledInstances() {
		String icalWithOverrides = """
				BEGIN:VCALENDAR
				VERSION:2.0
				PRODID:DAVx5/4.5.12-ose ical4j/4.2.5
				BEGIN:VEVENT
				DTSTAMP:20260614T101118Z
				UID:a6ae4a6a-1b85-4ded-a16d-f9e37ecdc407
				SUMMARY:Systemplanung und IT-Sicherheit
				LOCATION:9.1.11
				DTSTART;TZID=Europe/Berlin:20260430T141500
				DTEND;TZID=Europe/Berlin:20260430T154500
				RRULE:FREQ=WEEKLY;WKST=MO;COUNT=4;BYDAY=TH
				END:VEVENT
				BEGIN:VEVENT
				DTSTAMP:20260614T101118Z
				UID:a6ae4a6a-1b85-4ded-a16d-f9e37ecdc407
				RECURRENCE-ID;TZID=Europe/Berlin:20260507T141500
				SUMMARY:Systemplanung Extended Lab
				LOCATION:Lab 2.04
				DTSTART;TZID=Europe/Berlin:20260507T141500
				DTEND;TZID=Europe/Berlin:20260507T173000
				END:VEVENT
				BEGIN:VEVENT
				DTSTAMP:20260614T101118Z
				UID:a6ae4a6a-1b85-4ded-a16d-f9e37ecdc407
				RECURRENCE-ID;TZID=Europe/Berlin:20260514T141500
				SUMMARY:Systemplanung Moved to Friday
				DTSTART;TZID=Europe/Berlin:20260515T100000
				DTEND;TZID=Europe/Berlin:20260515T113000
				END:VEVENT
				BEGIN:VEVENT
				DTSTAMP:20260614T101118Z
				UID:a6ae4a6a-1b85-4ded-a16d-f9e37ecdc407
				RECURRENCE-ID;TZID=Europe/Berlin:20260521T141500
				SUMMARY:Cancelled Lecture
				STATUS:CANCELLED
				DTSTART;TZID=Europe/Berlin:20260521T141500
				DTEND;TZID=Europe/Berlin:20260521T154500
				END:VEVENT
				END:VCALENDAR
				""";

		// Master occurrences: Apr 30 (normal), May 7 (resized+renamed), May 14 (moved to May 15), May 21 (cancelled)
		List<ExpandedOccurrence> occurrences = service.expandEventOccurrences(
				icalWithOverrides,
				OffsetDateTime.of(2026, 4, 29, 0, 0, 0, 0, ZoneOffset.UTC),
				OffsetDateTime.of(2026, 5, 25, 23, 59, 0, 0, ZoneOffset.UTC));

		assertEquals(3, occurrences.size());

		// 1. Apr 30 — untouched master occurrence (14:15–15:45)
		ExpandedOccurrence occ1 = occurrences.get(0);
		assertEquals(LocalDate.of(2026, 4, 30), occ1.startTime().toLocalDate());
		assertEquals(15, occ1.endTime().getHour());
		assertEquals(45, occ1.endTime().getMinute());
		assertNull(occ1.summaryOverride());

		// 2. May 7 — resized to 14:15–17:30 with overridden summary & location
		ExpandedOccurrence occ2 = occurrences.get(1);
		assertEquals(LocalDate.of(2026, 5, 7), occ2.startTime().toLocalDate());
		assertEquals(17, occ2.endTime().getHour());
		assertEquals(30, occ2.endTime().getMinute());
		assertEquals("Systemplanung Extended Lab", occ2.summaryOverride());
		assertEquals("Lab 2.04", occ2.locationOverride());

		// 3. May 14 moved to Friday May 15 10:00–11:30 (May 21 cancelled -> absent)
		ExpandedOccurrence occ3 = occurrences.get(2);
		assertEquals(LocalDate.of(2026, 5, 15), occ3.startTime().toLocalDate());
		assertEquals(10, occ3.startTime().getHour());
		assertEquals(11, occ3.endTime().getHour());
		assertEquals("Systemplanung Moved to Friday", occ3.summaryOverride());
	}

	@Test
	void buildsAndLosslesslyUpdatesVeventAndVtodoDetails() {
		OffsetDateTime start = OffsetDateTime.of(2026, 12, 26, 10, 0, 0, 0, ZoneOffset.ofHours(1));
		OffsetDateTime end = OffsetDateTime.of(2026, 12, 26, 11, 30, 0, 0, ZoneOffset.ofHours(1));

		String createdEvent = service.buildNewEventIcal(
				"ev-uid-1", "Architecture Review", "Discuss Phase 2B", "Room 101", start, end, false);
		ParsedEvent parsed = service.parseEvent(createdEvent).orElseThrow();
		assertEquals("ev-uid-1", parsed.uid());
		assertEquals("Architecture Review", parsed.summary());
		assertEquals("Room 101", parsed.location());
		assertFalse(parsed.allDay());

		// Lossless update preserves custom X- property
		String withCustom = createdEvent.replace("END:VEVENT", "X-CUSTOM-TAG:keep\r\nEND:VEVENT");
		String updatedEvent = service.updateEventInIcal(
				withCustom, "ev-uid-1", "Architecture Review v2", "Updated notes", "Room 202",
				start.plusDays(1), end.plusDays(1), false);
		assertTrue(updatedEvent.contains("X-CUSTOM-TAG:keep"));
		ParsedEvent reparsed = service.parseEvent(updatedEvent).orElseThrow();
		assertEquals("Architecture Review v2", reparsed.summary());
		assertEquals("Room 202", reparsed.location());
		assertEquals(LocalDate.of(2026, 12, 27), reparsed.startTime().toLocalDate());

		// All-day event
		String allDay = service.buildNewEventIcal(
				"ev-allday-1", "Vacation", null, null, start, start.plusDays(1), true);
		assertTrue(service.parseEvent(allDay).orElseThrow().allDay());

		// Lossless VTODO detail update & reparenting (preserves RELTYPE=SIBLING and X-CUSTOM)
		String existingTask = """
				BEGIN:VCALENDAR
				VERSION:2.0
				PRODID:-//Nextcloud//EN
				BEGIN:VTODO
				UID:task-edit-1
				SUMMARY:Old Title
				STATUS:NEEDS-ACTION
				RELATED-TO;RELTYPE=SIBLING:sib-uid
				RELATED-TO;RELTYPE=PARENT:old-parent
				X-NEXTCLOUD-KEEP:yes
				END:VTODO
				END:VCALENDAR
				""";
		String editedTask = service.updateTaskDetailsInIcal(
				existingTask, "task-edit-1", "New Title", "Updated desc", LocalDate.of(2026, 12, 30), 1, "new-parent");
		assertTrue(editedTask.contains("X-NEXTCLOUD-KEEP:yes"));
		assertTrue(editedTask.contains("sib-uid"));
		assertFalse(editedTask.contains("old-parent"));
		ParsedTask parsedTask = service.parseTask(editedTask).orElseThrow();
		assertEquals("New Title", parsedTask.summary());
		assertEquals("new-parent", parsedTask.parentUid());
		assertEquals((short) 1, parsedTask.priority());

		// Clearing parent removes PARENT RELATED-TO while keeping SIBLING
		String promotedTask = service.updateTaskDetailsInIcal(
				editedTask, "task-edit-1", "New Title", null, null, 0, null);
		assertTrue(promotedTask.contains("sib-uid"));
		assertNull(service.parseTask(promotedTask).orElseThrow().parentUid());
	}
}
