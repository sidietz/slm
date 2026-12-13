package de.oberamsystems.slm.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import de.oberamsystems.slm.model.AccountingAttachment;
import de.oberamsystems.slm.model.AccountingAttachmentRepository;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.AccountingTransactionRepository;

class AccountingAttachmentStorageServiceTest {

	@TempDir
	Path tempDir;

	private AccountingAttachmentRepository attachmentRepo;
	private AccountingTransactionRepository transactionRepo;
	private AccountingAttachmentStorageService service;

	@BeforeEach
	void setUp() {
		attachmentRepo = mock(AccountingAttachmentRepository.class);
		transactionRepo = mock(AccountingTransactionRepository.class);
		service = new AccountingAttachmentStorageService(tempDir.toString(), attachmentRepo, transactionRepo);
	}

	@Test
	void blocksPathTraversalFilenames() {
		assertThrows(SecurityException.class, () -> service.resolveSafePath("../secret.pdf"));
		assertThrows(SecurityException.class, () -> service.resolveSafePath("/etc/passwd"));
		assertThrows(SecurityException.class, () -> service.resolveSafePath("sub/file.pdf"));
		assertThrows(SecurityException.class, () -> service.resolveSafePath("..\\windows.ini"));
	}

	@Test
	void rejectsUnsupportedFileExtensions() {
		UUID txId = UUID.randomUUID();
		when(transactionRepo.findById(txId)).thenReturn(Optional.of(new AccountingTransaction()));

		MockMultipartFile exe = new MockMultipartFile(
				"file", "malware.exe", "application/octet-stream", new byte[] { 1, 2, 3 });

		assertThrows(IllegalArgumentException.class, () -> service.store(txId, exe));
	}

	@Test
	void storesAndLoadsOriginalBytesWithoutModification() throws Exception {
		UUID txId = UUID.randomUUID();
		AccountingTransaction tx = new AccountingTransaction();
		tx.setId(txId);
		when(transactionRepo.findById(txId)).thenReturn(Optional.of(tx));
		when(attachmentRepo.save(any(AccountingAttachment.class))).thenAnswer(inv -> inv.getArgument(0));

		byte[] payload = "%PDF-1.7 sample receipt bytes".getBytes();
		MockMultipartFile pdf = new MockMultipartFile("file", "rewe-receipt.pdf", "application/pdf", payload);

		AccountingAttachment saved = service.store(txId, pdf);
		assertEquals("rewe-receipt.pdf", saved.getOriginalFilename());
		assertEquals(payload.length, saved.getFileSize());

		byte[] loaded = service.loadBytes(saved);
		assertArrayEquals(payload, loaded);
	}
}
