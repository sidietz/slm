package de.oberamsystems.slm.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class AccountingTransactionCsvServiceTest {

	@Test
	void parsesGermanAndIsoDates() {
		assertEquals(LocalDate.of(2026, 12, 13), AccountingTransactionCsvService.parseDate("13.12.2026"));
		assertEquals(LocalDate.of(2026, 12, 13), AccountingTransactionCsvService.parseDate("2026-12-13"));
		assertEquals(LocalDate.of(2026, 12, 13), AccountingTransactionCsvService.parseDate("13/12/2026"));
	}

	@Test
	void parsesGermanAndUsAmounts() {
		assertEquals(0, new BigDecimal("-1234.56").compareTo(AccountingTransactionCsvService.parseAmount("-1.234,56 €")));
		assertEquals(0, new BigDecimal("42.50").compareTo(AccountingTransactionCsvService.parseAmount("42,50 EUR")));
		assertEquals(0, new BigDecimal("1234.56").compareTo(AccountingTransactionCsvService.parseAmount("1,234.56")));
		assertEquals(0, new BigDecimal("-99.95").compareTo(AccountingTransactionCsvService.parseAmount("-99.95")));
	}
}
