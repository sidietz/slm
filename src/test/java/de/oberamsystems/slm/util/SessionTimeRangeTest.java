package de.oberamsystems.slm.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import org.junit.jupiter.api.Test;

public class SessionTimeRangeTest {

	private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

	@Test
	void testFromParamParsingAndFallbacks() {
		assertEquals(SessionTimeRange.WTD, SessionTimeRange.fromParam("wtd"));
		assertEquals(SessionTimeRange.LAST_WEEK, SessionTimeRange.fromParam("LAST_WEEK"));
		assertEquals(SessionTimeRange.MTD, SessionTimeRange.fromParam("mtd"));
		assertEquals(SessionTimeRange.LAST_MONTH, SessionTimeRange.fromParam("month"));
		assertEquals(SessionTimeRange.LAST_MONTH, SessionTimeRange.fromParam("LAST_MONTH"));
		assertEquals(SessionTimeRange.YEAR, SessionTimeRange.fromParam("year"));
		assertEquals(SessionTimeRange.YEAR, SessionTimeRange.fromParam("ytd"));
		assertEquals(SessionTimeRange.TOTAL, SessionTimeRange.fromParam(null));
		assertEquals(SessionTimeRange.TOTAL, SessionTimeRange.fromParam(""));
		assertEquals(SessionTimeRange.TOTAL, SessionTimeRange.fromParam("invalid"));
	}

	@Test
	void testBoundariesInMidDecember() {
		// Tuesday 2026-12-08 15:00 CET -> Monday of current week is 2026-12-07
		ZonedDateTime now = ZonedDateTime.of(2026, 12, 8, 15, 0, 0, 0, BERLIN);

		OffsetDateTime mondayThisWeek = ZonedDateTime.of(2026, 12, 7, 0, 0, 0, 0, BERLIN).toOffsetDateTime();
		OffsetDateTime sundayLastWeekLate = ZonedDateTime.of(2026, 12, 6, 23, 59, 0, 0, BERLIN).toOffsetDateTime();
		OffsetDateTime mondayLastWeek = ZonedDateTime.of(2026, 11, 30, 0, 0, 0, 0, BERLIN).toOffsetDateTime();
		OffsetDateTime novMid = ZonedDateTime.of(2026, 11, 15, 12, 0, 0, 0, BERLIN).toOffsetDateTime();
		OffsetDateTime decFirst = ZonedDateTime.of(2026, 12, 1, 0, 0, 0, 0, BERLIN).toOffsetDateTime();
		OffsetDateTime prevYear = ZonedDateTime.of(2025, 12, 31, 23, 59, 0, 0, BERLIN).toOffsetDateTime();

		// WTD: [2026-12-07, 2026-12-09)
		assertTrue(SessionTimeRange.WTD.matches(mondayThisWeek, now));
		assertFalse(SessionTimeRange.WTD.matches(sundayLastWeekLate, now));
		assertEquals("07.12.2026 – 08.12.2026", SessionTimeRange.WTD.formatWindow(now));

		// LAST_WEEK: [2026-11-30, 2026-12-07)
		assertTrue(SessionTimeRange.LAST_WEEK.matches(mondayLastWeek, now));
		assertTrue(SessionTimeRange.LAST_WEEK.matches(sundayLastWeekLate, now));
		assertFalse(SessionTimeRange.LAST_WEEK.matches(mondayThisWeek, now));
		assertEquals("30.11.2026 – 06.12.2026", SessionTimeRange.LAST_WEEK.formatWindow(now));

		// MTD: [2026-12-01, 2026-12-09)
		assertTrue(SessionTimeRange.MTD.matches(decFirst, now));
		assertFalse(SessionTimeRange.MTD.matches(mondayLastWeek, now));
		assertEquals("01.12.2026 – 08.12.2026", SessionTimeRange.MTD.formatWindow(now));

		// LAST_MONTH: [2026-11-01, 2026-12-01)
		assertTrue(SessionTimeRange.LAST_MONTH.matches(novMid, now));
		assertTrue(SessionTimeRange.LAST_MONTH.matches(mondayLastWeek, now));
		assertFalse(SessionTimeRange.LAST_MONTH.matches(decFirst, now));
		assertEquals("01.11.2026 – 30.11.2026", SessionTimeRange.LAST_MONTH.formatWindow(now));

		// YEAR: [2026-01-01, 2026-12-09)
		assertTrue(SessionTimeRange.YEAR.matches(novMid, now));
		assertFalse(SessionTimeRange.YEAR.matches(prevYear, now));
		assertEquals("01.01.2026 – 08.12.2026", SessionTimeRange.YEAR.formatWindow(now));

		// TOTAL: everything
		assertTrue(SessionTimeRange.TOTAL.matches(prevYear, now));
		assertTrue(SessionTimeRange.TOTAL.matches(null, now));
		assertEquals("All Time", SessionTimeRange.TOTAL.formatWindow(now));
	}

	@Test
	void testJanuaryYearRollover() {
		// Friday 2027-01-01 10:00 CET
		ZonedDateTime jan1 = ZonedDateTime.of(2027, 1, 1, 10, 0, 0, 0, BERLIN);
		assertEquals("01.12.2026 – 31.12.2026", SessionTimeRange.LAST_MONTH.formatWindow(jan1));
		assertEquals("01.01.2027", SessionTimeRange.MTD.formatWindow(jan1));
		assertEquals("01.01.2027", SessionTimeRange.YEAR.formatWindow(jan1));
	}
}
