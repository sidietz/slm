package de.oberamsystems.slm.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

import de.oberamsystems.slm.model.LabResultCategory;
import de.oberamsystems.slm.model.LabResultFlag;
import de.oberamsystems.slm.service.DocumentOcrService.ExtractedLabReport;
import de.oberamsystems.slm.service.DocumentOcrService.ExtractedReceipt;
import tools.jackson.databind.ObjectMapper;

public class DocumentOcrServiceTest {

	@Test
	void extractsDigitalLabPdfIncludingDrugLevelAndReferenceRange() throws Exception {
		byte[] pdf = createSimplePdf(List.of(
				"MVZ Labor Muenchen - Laborbefund",
				"Datum: 15.12.2026",
				"Ferritin 45,2 ng/mL (30 - 400)",
				"TSH basal 2,15 mIU/L (0,27 - 4,20)",
				"Lithium Talspiegel 0,85 mmol/L (0,60 - 1,20)"));

		DocumentOcrService service = new DocumentOcrService(
				new ObjectMapper(), false, "", false, "tesseract", false, "paddleocr", "german", 5);
		ExtractedLabReport parsed = service.extractLabReport(pdf, "application/pdf", "labor_dec2026.pdf", List.of("Lithium"), false);

		assertEquals("REGEX_FALLBACK", parsed.extractionMode());
		assertEquals(LocalDate.of(2026, 12, 15), parsed.reportDate());
		assertTrue(parsed.items().size() >= 3, "Expected >= 3 parsed analytes, got: " + parsed.items());

		var lithium = parsed.items().stream().filter(i -> i.analyteName().toLowerCase().contains("lithium")).findFirst().orElseThrow();
		assertEquals("DRUG_LEVEL", lithium.category());
		assertEquals("TROUGH", lithium.doseTiming());
		assertEquals(new BigDecimal("0.85"), lithium.numericValue());
		assertEquals(new BigDecimal("0.60"), lithium.referenceMin());
		assertEquals(new BigDecimal("1.20"), lithium.referenceMax());
		assertEquals("Lithium", lithium.matchedMedicationName());
	}

	@Test
	void extractsDigitalGermanReceiptPdfWithTotalAndVat() throws Exception {
		byte[] pdf = createSimplePdf(List.of(
				"REWE Markt GmbH",
				"Datum: 20.12.2026",
				"Bio Hafermilch 2,49",
				"MwSt 7% 2,85",
				"Summe EUR 43,55"));

		DocumentOcrService service = new DocumentOcrService(
				new ObjectMapper(), false, "", false, "tesseract", false, "paddleocr", "german", 5);
		ExtractedReceipt parsed = service.extractReceipt(pdf, "application/pdf", "rewe_bon.pdf", false);

		assertEquals("REWE Markt GmbH", parsed.merchantName());
		assertEquals(LocalDate.of(2026, 12, 20), parsed.receiptDate());
		assertEquals(new BigDecimal("43.55"), parsed.totalAmount());
		assertEquals(new BigDecimal("2.85"), parsed.vatAmount());
		assertEquals("ACCOUNTING", parsed.suggestedTargetDomain());
	}

	@Test
	void parsesPaddleOcrV2AndV3OutputsCleanly() {
		String v2 = "[2026/12/25 22:00:00] ppocr INFO: [[[10, 10], [90, 10], [90, 30], [10, 30]], ('REWE Markt', 0.992)]\n"
				+ "[2026/12/25 22:00:00] ppocr INFO: [[[10, 40], [90, 40], [90, 60], [10, 60]], ('Summe 19,99 EUR', 0.985)]";
		String parsedV2 = DocumentOcrService.parsePaddleOcrOutput(v2);
		assertTrue(parsedV2.contains("REWE Markt"));
		assertTrue(parsedV2.contains("Summe 19,99 EUR"));

		String v3 = "{'rec_texts': ['MVZ Labor', 'Ferritin 55,0 ng/mL'], 'rec_scores': [0.99, 0.98]}";
		String parsedV3 = DocumentOcrService.parsePaddleOcrOutput(v3);
		assertTrue(parsedV3.contains("MVZ Labor"));
		assertTrue(parsedV3.contains("Ferritin 55,0 ng/mL"));
	}

	@Test
	void normalizesAnalyteKeysAndComputesClinicalAndTdmFlags() {
		assertEquals("vitamin_d_25oh", HealthService.normalizeAnalyteKey("25-OH-Vitamin D3"));
		assertEquals("lithium", HealthService.normalizeAnalyteKey("Lithium (Talspiegel)"));
		assertEquals(LabResultFlag.SUBTHERAPEUTIC,
				HealthService.computeFlag(new BigDecimal("0.4"), new BigDecimal("0.6"), new BigDecimal("1.2"), LabResultCategory.DRUG_LEVEL));
		assertEquals(LabResultFlag.THERAPEUTIC,
				HealthService.computeFlag(new BigDecimal("0.85"), new BigDecimal("0.6"), new BigDecimal("1.2"), LabResultCategory.DRUG_LEVEL));
		assertEquals(LabResultFlag.SUPRATHERAPEUTIC,
				HealthService.computeFlag(new BigDecimal("1.5"), new BigDecimal("0.6"), new BigDecimal("1.2"), LabResultCategory.DRUG_LEVEL));
		assertEquals(LabResultFlag.LOW,
				HealthService.computeFlag(new BigDecimal("15"), new BigDecimal("30"), new BigDecimal("400"), LabResultCategory.VITAMINS_MINERALS));
	}

	public static byte[] createSimplePdf(List<String> lines) throws Exception {
		try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
			PDPage page = new PDPage();
			doc.addPage(page);
			try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
				cs.beginText();
				cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
				cs.newLineAtOffset(50, 740);
				for (String line : lines) {
					cs.showText(line);
					cs.newLineAtOffset(0, -18);
				}
				cs.endText();
			}
			doc.save(baos);
			byte[] out = baos.toByteArray();
			assertNotNull(out);
			assertFalse(out.length == 0);
			return out;
		}
	}
}
