package de.oberamsystems.slm.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.oberamsystems.slm.model.AccountingAttachmentRepository;
import de.oberamsystems.slm.model.TaxDocumentRepository;
import de.oberamsystems.slm.model.TaxItemRepository;

class TaxDocumentStorageServiceTest {

	@TempDir
	Path tempDir;

	@Test
	void pathTraversalAttemptsAreRejected() {
		TaxDocumentStorageService storage = new TaxDocumentStorageService(
				tempDir.toString(),
				mock(TaxDocumentRepository.class),
				mock(TaxItemRepository.class),
				mock(AccountingAttachmentRepository.class),
				mock(AccountingAttachmentStorageService.class));

		assertThrows(SecurityException.class, () -> storage.resolveSafePath("../etc/passwd"));
		assertThrows(SecurityException.class, () -> storage.resolveSafePath("sub/file.pdf"));
		assertThrows(SecurityException.class, () -> storage.resolveSafePath("..\\secret.pdf"));

		Path ok = storage.resolveSafePath("valid-receipt.pdf");
		assertTrue(ok.startsWith(tempDir.toAbsolutePath().normalize()));
		assertEquals("valid-receipt.pdf", ok.getFileName().toString());
	}
}
