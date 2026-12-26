package de.oberamsystems.slm.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import de.oberamsystems.slm.model.AccountingAttachment;
import de.oberamsystems.slm.model.AccountingAttachmentRepository;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.AccountingTransactionRepository;

@Service
public class AccountingAttachmentStorageService {

	private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
			".pdf", ".jpg", ".jpeg", ".png", ".webp", ".heic");

	private final Path baseDir;
	private final AccountingAttachmentRepository attachmentRepo;
	private final AccountingTransactionRepository transactionRepo;

	public AccountingAttachmentStorageService(
			@Value("${slm.accounting.attachments-dir:./data/accounting-attachments}") String storageDir,
			AccountingAttachmentRepository attachmentRepo,
			AccountingTransactionRepository transactionRepo) {
		this.baseDir = Path.of(storageDir).toAbsolutePath().normalize();
		this.attachmentRepo = attachmentRepo;
		this.transactionRepo = transactionRepo;
	}

	@Transactional
	public AccountingAttachment store(UUID transactionId, MultipartFile file) throws IOException {
		if (file == null || file.isEmpty()) {
			throw new IllegalArgumentException("Uploaded receipt file must not be empty.");
		}
		AccountingTransaction tx = transactionRepo.findById(transactionId)
				.orElseThrow(() -> new IllegalArgumentException("Transaction not found: " + transactionId));
		if (tx.getBook() != null && tx.getBook().isClosed()) {
			throw new IllegalStateException(
					"Fiscal year " + tx.getBook().getFiscalYear() + " is closed and read-only.");
		}

		String originalName = file.getOriginalFilename();
		String safeOriginal = (originalName != null && !originalName.isBlank())
				? Path.of(originalName).getFileName().toString()
				: "receipt.pdf";
		return storeBytes(transactionId, file.getBytes(), safeOriginal, file.getContentType());
	}

	@Transactional
	public AccountingAttachment storeBytes(
			UUID transactionId,
			byte[] bytes,
			String originalFilename,
			@Nullable String contentType) throws IOException {
		if (bytes == null || bytes.length == 0) {
			throw new IllegalArgumentException("Uploaded receipt file must not be empty.");
		}
		AccountingTransaction tx = transactionRepo.findById(transactionId)
				.orElseThrow(() -> new IllegalArgumentException("Transaction not found: " + transactionId));
		if (tx.getBook() != null && tx.getBook().isClosed()) {
			throw new IllegalStateException(
					"Fiscal year " + tx.getBook().getFiscalYear() + " is closed and read-only.");
		}

		String safeOriginal = (originalFilename != null && !originalFilename.isBlank())
				? Path.of(originalFilename).getFileName().toString()
				: "receipt.pdf";
		String ext = extractExtension(safeOriginal);
		if (!ALLOWED_EXTENSIONS.contains(ext)) {
			throw new IllegalArgumentException(
					"Unsupported attachment type '" + ext + "'. Allowed: " + ALLOWED_EXTENSIONS);
		}

		String storedName = UUID.randomUUID() + ext;
		Path targetPath = resolveSafePath(storedName);

		Files.createDirectories(baseDir);
		Files.write(targetPath, bytes);

		String resolvedContentType = contentType;
		if (resolvedContentType == null || resolvedContentType.isBlank()) {
			resolvedContentType = ext.equals(".pdf") ? "application/pdf" : "application/octet-stream";
		}

		AccountingAttachment entity = new AccountingAttachment();
		entity.setTransaction(tx);
		entity.setOriginalFilename(safeOriginal);
		entity.setStoredFilename(storedName);
		entity.setContentType(resolvedContentType);
		entity.setFileSize(bytes.length);
		return attachmentRepo.save(entity);
	}

	public List<AccountingAttachment> listForTransaction(UUID transactionId) {
		return attachmentRepo.findByTransactionIdOrderByUploadedAtDesc(transactionId);
	}

	public AccountingAttachment getAttachment(UUID attachmentId) {
		return attachmentRepo.findById(attachmentId)
				.orElseThrow(() -> new IllegalArgumentException("Attachment not found: " + attachmentId));
	}

	public byte[] loadBytes(AccountingAttachment attachment) throws IOException {
		Path path = resolveSafePath(attachment.getStoredFilename());
		if (!Files.exists(path)) {
			throw new IOException("Attachment file not found on disk: " + attachment.getStoredFilename());
		}
		return Files.readAllBytes(path);
	}

	@Transactional
	public void delete(UUID attachmentId) throws IOException {
		AccountingAttachment attachment = getAttachment(attachmentId);
		if (attachment.getTransaction() != null && attachment.getTransaction().getBook() != null
				&& attachment.getTransaction().getBook().isClosed()) {
			throw new IllegalStateException(
					"Fiscal year " + attachment.getTransaction().getBook().getFiscalYear() + " is closed and read-only.");
		}
		Path path = resolveSafePath(attachment.getStoredFilename());
		attachmentRepo.delete(attachment);
		Files.deleteIfExists(path);
	}

	Path resolveSafePath(String storedFilename) {
		if (storedFilename == null || storedFilename.isBlank()
				|| storedFilename.contains("..")
				|| storedFilename.contains("/")
				|| storedFilename.contains("\\")) {
			throw new SecurityException("Invalid attachment filename: " + storedFilename);
		}
		Path targetPath = baseDir.resolve(storedFilename).normalize().toAbsolutePath();
		if (!targetPath.startsWith(baseDir)) {
			throw new SecurityException("Path traversal attempt blocked: " + storedFilename);
		}
		return targetPath;
	}

	private static String extractExtension(String filename) {
		int dot = filename.lastIndexOf('.');
		if (dot < 0 || dot == filename.length() - 1) {
			return "";
		}
		return filename.substring(dot).toLowerCase(Locale.ROOT);
	}
}
