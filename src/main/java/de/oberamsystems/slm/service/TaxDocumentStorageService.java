package de.oberamsystems.slm.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import de.oberamsystems.slm.model.AccountingAttachment;
import de.oberamsystems.slm.model.AccountingAttachmentRepository;
import de.oberamsystems.slm.model.TaxDocument;
import de.oberamsystems.slm.model.TaxDocumentRepository;
import de.oberamsystems.slm.model.TaxDocumentType;
import de.oberamsystems.slm.model.TaxItem;
import de.oberamsystems.slm.model.TaxItemRepository;

@Service
public class TaxDocumentStorageService {

	private final Path baseDir;
	private final TaxDocumentRepository documentRepo;
	private final TaxItemRepository taxItemRepo;
	private final AccountingAttachmentRepository accountingAttachmentRepo;
	private final AccountingAttachmentStorageService accountingAttachmentStorage;

	public TaxDocumentStorageService(
			@Value("${slm.tax.documents-dir:./data/tax-documents}") String storageDir,
			TaxDocumentRepository documentRepo,
			TaxItemRepository taxItemRepo,
			AccountingAttachmentRepository accountingAttachmentRepo,
			AccountingAttachmentStorageService accountingAttachmentStorage) {
		this.baseDir = Path.of(storageDir).toAbsolutePath().normalize();
		this.documentRepo = documentRepo;
		this.taxItemRepo = taxItemRepo;
		this.accountingAttachmentRepo = accountingAttachmentRepo;
		this.accountingAttachmentStorage = accountingAttachmentStorage;
	}

	@Transactional
	public TaxDocument uploadPdf(UUID taxItemId, TaxDocumentType documentType, MultipartFile file) throws IOException {
		if (file == null || file.isEmpty()) {
			throw new IllegalArgumentException("Uploaded PDF file must not be empty.");
		}
		TaxItem item = taxItemRepo.findById(taxItemId)
				.orElseThrow(() -> new IllegalArgumentException("Tax item not found: " + taxItemId));

		String originalName = file.getOriginalFilename();
		String safeOriginal = (originalName != null && !originalName.isBlank())
				? Path.of(originalName).getFileName().toString()
				: "receipt.pdf";
		if (!safeOriginal.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
			throw new IllegalArgumentException("Only PDF files (.pdf) are supported for tax receipts.");
		}

		// Replace any existing document on this tax item (1 PDF per tax item)
		Optional<TaxDocument> existingOpt = documentRepo.findByTaxItemId(taxItemId);
		if (existingOpt.isPresent()) {
			TaxDocument old = existingOpt.get();
			deleteStoredFileQuietly(old.getStoredFilename());
			documentRepo.delete(old);
			documentRepo.flush();
		}

		String storedName = UUID.randomUUID() + ".pdf";
		Path targetPath = resolveSafePath(storedName);
		Files.createDirectories(baseDir);
		byte[] bytes = file.getBytes();
		Files.write(targetPath, bytes);

		TaxDocument doc = new TaxDocument();
		doc.setTaxItem(item);
		doc.setDocumentType(documentType);
		doc.setAccountingAttachment(null);
		doc.setOriginalFilename(safeOriginal);
		doc.setStoredFilename(storedName);
		doc.setContentType("application/pdf");
		doc.setFileSize((long) bytes.length);
		return documentRepo.saveAndFlush(doc);
	}

	@Transactional
	public TaxDocument linkAccountingAttachment(UUID taxItemId, TaxDocumentType documentType, UUID accountingAttachmentId) {
		TaxItem item = taxItemRepo.findById(taxItemId)
				.orElseThrow(() -> new IllegalArgumentException("Tax item not found: " + taxItemId));
		AccountingAttachment att = accountingAttachmentRepo.findById(accountingAttachmentId)
				.orElseThrow(() -> new IllegalArgumentException("Accounting attachment not found: " + accountingAttachmentId));

		Optional<TaxDocument> existingOpt = documentRepo.findByTaxItemId(taxItemId);
		if (existingOpt.isPresent()) {
			TaxDocument old = existingOpt.get();
			deleteStoredFileQuietly(old.getStoredFilename());
			documentRepo.delete(old);
			documentRepo.flush();
		}

		TaxDocument doc = new TaxDocument();
		doc.setTaxItem(item);
		doc.setDocumentType(documentType);
		doc.setAccountingAttachment(att);
		doc.setOriginalFilename(att.getOriginalFilename());
		doc.setContentType(att.getContentType());
		doc.setFileSize(att.getFileSize());
		return documentRepo.saveAndFlush(doc);
	}

	public byte[] loadBytes(TaxDocument doc) throws IOException {
		if (doc.getAccountingAttachment() != null) {
			return accountingAttachmentStorage.loadBytes(doc.getAccountingAttachment());
		}
		String stored = doc.getStoredFilename();
		if (stored == null || stored.isBlank()) {
			throw new IllegalStateException("Tax document has no stored file.");
		}
		Path targetPath = resolveSafePath(stored);
		return Files.readAllBytes(targetPath);
	}

	public TaxDocument getDocument(UUID documentId) {
		return documentRepo.findById(documentId)
				.orElseThrow(() -> new IllegalArgumentException("Tax document not found: " + documentId));
	}

	@Transactional
	public void deleteDocument(UUID documentId) {
		TaxDocument doc = getDocument(documentId);
		deleteStoredFileQuietly(doc.getStoredFilename());
		documentRepo.delete(doc);
	}

	/**
	 * ADR 007 canonical path traversal defense.
	 */
	public Path resolveSafePath(String filename) {
		if (filename == null || filename.isBlank() || filename.contains("/") || filename.contains("\\") || filename.contains("..")) {
			throw new SecurityException("Invalid filename rejected by path traversal defense: " + filename);
		}
		Path targetPath = baseDir.resolve(filename).normalize().toAbsolutePath();
		if (!targetPath.startsWith(baseDir)) {
			throw new SecurityException("Path traversal attempt detected: " + filename);
		}
		return targetPath;
	}

	private void deleteStoredFileQuietly(@Nullable String storedFilename) {
		if (storedFilename == null || storedFilename.isBlank()) {
			return;
		}
		try {
			Files.deleteIfExists(resolveSafePath(storedFilename));
		} catch (Exception ignored) {
			// Best-effort cleanup
		}
	}
}
