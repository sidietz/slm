package de.oberamsystems.slm.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import org.junit.jupiter.api.Test;

class SalaryTimeRangeTest {

	private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
	// 2026-12-21 is in Q4 2026
	private static final ZonedDateTime NOW_DEC = ZonedDateTime.of(2026, 12, 21, 15, 30, 0, 0, BERLIN);
	// 2026-02-15 is in Q1 2026 (tests year rollover for LAST_QUARTER -> Q4 2025)
	private static final ZonedDateTime NOW_FEB = ZonedDateTime.of(2026, 2, 15, 10, 0, 0, 0, BERLIN);

	@Test
	void fromParamDefaultsAndAliases() {
		assertEquals(SalaryTimeRange.THIS_MONTH, SalaryTimeRange.fromParam(null));
		assertEquals(SalaryTimeRange.THIS_MONTH, SalaryTimeRange.fromParam(""));
		assertEquals(SalaryTimeRange.THIS_MONTH, SalaryTimeRange.fromParam("invalid"));
		assertEquals(SalaryTimeRange.THIS_MONTH, SalaryTimeRange.fromParam("mtd"));
		assertEquals(SalaryTimeRange.LAST_MONTH, SalaryTimeRange.fromParam("LAST_MONTH"));
		assertEquals(SalaryTimeRange.THIS_QUARTER, SalaryTimeRange.fromParam("qtd"));
		assertEquals(SalaryTimeRange.LAST_QUARTER, SalaryTimeRange.fromParam("last_quarter"));
		assertEquals(SalaryTimeRange.THIS_YEAR, SalaryTimeRange.fromParam("ytd"));
		assertEquals(SalaryTimeRange.LAST_YEAR, SalaryTimeRange.fromParam("LAST_YEAR"));
		assertEquals(SalaryTimeRange.TOTAL, SalaryTimeRange.fromParam("total"));
	}

	@Test
	void monthAndQuarterAndYearBoundariesInQ4() {
		assertEquals("01.12.2026 – 21.12.2026", SalaryTimeRange.THIS_MONTH.formatWindow(NOW_DEC));
		assertEquals("01.11.2026 – 30.11.2026", SalaryTimeRange.LAST_MONTH.formatWindow(NOW_DEC));
		assertEquals("01.10.2026 – 21.12.2026", SalaryTimeRange.THIS_QUARTER.formatWindow(NOW_DEC));
		assertEquals("01.07.2026 – 30.09.2026", SalaryTimeRange.LAST_QUARTER.formatWindow(NOW_DEC));
		assertEquals("01.01.2026 – 21.12.2026", SalaryTimeRange.THIS_YEAR.formatWindow(NOW_DEC));
		assertEquals("01.01.2025 – 31.12.2025", SalaryTimeRange.LAST_YEAR.formatWindow(NOW_DEC));
		assertEquals("All Time", SalaryTimeRange.TOTAL.formatWindow(NOW_DEC));
		assertNull(SalaryTimeRange.TOTAL.getStartInclusive(NOW_DEC));
		assertNull(SalaryTimeRange.TOTAL.getEndExclusive(NOW_DEC));
	}

	@Test
	void quarterRolloverAcrossYearBoundary() {
		assertEquals("01.01.2026 – 15.02.2026", SalaryTimeRange.THIS_QUARTER.formatWindow(NOW_FEB));
		assertEquals("01.10.2025 – 31.12.2025", SalaryTimeRange.LAST_QUARTER.formatWindow(NOW_FEB));
		assertEquals("01.01.2026 – 31.01.2026", SalaryTimeRange.LAST_MONTH.formatWindow(NOW_FEB));
	}

	@Test
	void matchesChecksInclusiveStartAndExclusiveEnd() {
		OffsetDateTime dec01 = ZonedDateTime.of(2026, 12, 1, 0, 0, 0, 0, BERLIN).toOffsetDateTime();
		OffsetDateTime nov30 = ZonedDateTime.of(2026, 11, 30, 23, 59, 0, 0, BERLIN).toOffsetDateTime();
		OffsetDateTime jul01 = ZonedDateTime.of(2026, 7, 1, 0, 0, 0, 0, BERLIN).toOffsetDateTime();
		OffsetDateTime sep30 = ZonedDateTime.of(2026, 9, 30, 23, 59, 0, 0, BERLIN).toOffsetDateTime();
		OffsetDateTime oct01 = ZonedDateTime.of(2026, 10, 1, 0, 0, 0, 0, BERLIN).toOffsetDateTime();
		OffsetDateTime year2025 = ZonedDateTime.of(2025, 6, 15, 12, 0, 0, 0, BERLIN).toOffsetDateTime();

		assertTrue(SalaryTimeRange.THIS_MONTH.matches(dec01, NOW_DEC));
		assertFalse(SalaryTimeRange.THIS_MONTH.matches(nov30, NOW_DEC));
		assertTrue(SalaryTimeRange.LAST_MONTH.matches(nov30, NOW_DEC));
		assertFalse(SalaryTimeRange.LAST_MONTH.matches(dec01, NOW_DEC));

		assertTrue(SalaryTimeRange.LAST_QUARTER.matches(jul01, NOW_DEC));
		assertTrue(SalaryTimeRange.LAST_QUARTER.matches(sep30, NOW_DEC));
		assertFalse(SalaryTimeRange.LAST_QUARTER.matches(oct01, NOW_DEC));
		assertTrue(SalaryTimeRange.THIS_QUARTER.matches(oct01, NOW_DEC));

		assertTrue(SalaryTimeRange.LAST_YEAR.matches(year2025, NOW_DEC));
		assertFalse(SalaryTimeRange.THIS_YEAR.matches(year2025, NOW_DEC));
		assertTrue(SalaryTimeRange.TOTAL.matches(year2025, NOW_DEC));
		assertFalse(SalaryTimeRange.THIS_MONTH.matches(null, NOW_DEC));
	}
}
