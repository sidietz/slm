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
}
