package de.oberamsystems.slm.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class AccountingCsvServiceTest {

	@Test
	void parseCsvLineHandlesQuotedCommasAndRgbColors() {
		String line = "EXPENSE,Aufwendungen:Fahrtkosten:Fahrkarten,Fahrkarten,,\"Fahrkarten Bus, Bahn, Flugzeug\",,,EUR,CURRENCY,F,F,F";
		List<String> cols = AccountingCsvService.parseCsvLine(line, ',');
		assertEquals(12, cols.size());
		assertEquals("EXPENSE", cols.get(0));
		assertEquals("Aufwendungen:Fahrtkosten:Fahrkarten", cols.get(1));
		assertEquals("Fahrkarten Bus, Bahn, Flugzeug", cols.get(4));
		assertEquals("EUR", cols.get(7));
		assertEquals("F", cols.get(11));

		String rgbLine = "ASSET,Aktiva:Geldanlagen:Fondsrente Europa,Fondsrente Europa,,,\"rgb(237,236,235)\",,EUR,CURRENCY,F,F,F";
		List<String> rgbCols = AccountingCsvService.parseCsvLine(rgbLine, ',');
		assertEquals(12, rgbCols.size());
		assertEquals("rgb(237,236,235)", rgbCols.get(5));
		assertTrue(rgbCols.get(7).equals("EUR"));
	}
}
