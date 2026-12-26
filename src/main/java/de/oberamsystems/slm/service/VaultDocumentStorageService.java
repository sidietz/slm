package de.oberamsystems.slm.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AppointmentRepository;
import de.oberamsystems.slm.model.CarRepository;
import de.oberamsystems.slm.model.ContractRepository;
import de.oberamsystems.slm.model.CourseRepository;
import de.oberamsystems.slm.model.DoctorRepository;
import de.oberamsystems.slm.model.DocumentCategory;
import de.oberamsystems.slm.model.HumanRepository;
import de.oberamsystems.slm.model.VaultDocument;
import de.oberamsystems.slm.model.VaultDocumentRepository;

@Service
public class VaultDocumentStorageService {

	private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
			".pdf", ".jpg", ".jpeg", ".png", ".webp", ".heic");

	private final Path baseDir;
	private final VaultDocumentRepository documentRepo;
	private final ContractRepository contractRepo;
	private final CarRepository carRepo;
	private final DoctorRepository doctorRepo;
	private final AppointmentRepository appointmentRepo;
	private final CourseRepository courseRepo;
	private final HumanRepository humanRepo;

	public VaultDocumentStorageService(
			@Value("${slm.documents.dir:./data/documents}") String storageDir,
			VaultDocumentRepository documentRepo,
			ContractRepository contractRepo,
			CarRepository carRepo,
			DoctorRepository doctorRepo,
			AppointmentRepository appointmentRepo,
			CourseRepository courseRepo,
			HumanRepository humanRepo) {
		this.baseDir = Path.of(storageDir).toAbsolutePath().normalize();
		this.documentRepo = documentRepo;
		this.contractRepo = contractRepo;
		this.carRepo = carRepo;
		this.doctorRepo = doctorRepo;
		this.appointmentRepo = appointmentRepo;
		this.courseRepo = courseRepo;
		this.humanRepo = humanRepo;
	}

	@Transactional
	public VaultDocument store(
			MultipartFile file,
			@Nullable String title,
			@Nullable DocumentCategory category,
			@Nullable LocalDate documentDate,
			@Nullable LocalDate expiryDate,
			@Nullable Integer reminderDaysBefore,
			@Nullable String issuer,
			@Nullable String tags,
			@Nullable String notes,
			@Nullable Long contractId,
			@Nullable Long carId,
			@Nullable Long doctorId,
			@Nullable Long appointmentId,
			@Nullable Long courseId,
			@Nullable Long humanId) throws IOException {
		if (file == null || file.isEmpty()) {
			throw new IllegalArgumentException("Uploaded document file must not be empty.");
		}
		String originalName = file.getOriginalFilename();
		String safeOriginal = (originalName != null && !originalName.isBlank())
				? Path.of(originalName).getFileName().toString()
				: "document.pdf";
		byte[] bytes = file.getBytes();
		String contentType = file.getContentType();
		return storeBytes(bytes, safeOriginal, contentType, title, category, documentDate, expiryDate,
				reminderDaysBefore, issuer, tags, notes, contractId, carId, doctorId, appointmentId, courseId, humanId);
	}

	@Transactional
	public VaultDocument storeBytes(
			byte[] bytes,
			String originalFilename,
			@Nullable String contentType,
			@Nullable String title,
			@Nullable DocumentCategory category,
			@Nullable LocalDate documentDate,
			@Nullable LocalDate expiryDate,
			@Nullable Integer reminderDaysBefore,
			@Nullable String issuer,
			@Nullable String tags,
			@Nullable String notes,
			@Nullable Long contractId,
			@Nullable Long carId,
			@Nullable Long doctorId,
			@Nullable Long appointmentId,
			@Nullable Long courseId,
			@Nullable Long humanId) throws IOException {
		if (bytes == null || bytes.length == 0) {
			throw new IllegalArgumentException("Document content must not be empty.");
		}
		String safeOriginal = (originalFilename != null && !originalFilename.isBlank())
				? Path.of(originalFilename).getFileName().toString()
				: "document.pdf";
		String ext = extractExtension(safeOriginal);
		if (!ALLOWED_EXTENSIONS.contains(ext)) {
			throw new IllegalArgumentException(
					"Unsupported document type '" + ext + "'. Allowed: " + ALLOWED_EXTENSIONS);
		}

		String storedName = UUID.randomUUID() + ext;
		Path targetPath = resolveSafePath(storedName);
		Files.createDirectories(baseDir);
		Files.write(targetPath, bytes);

		String resolvedContentType = (contentType != null && !contentType.isBlank())
				? contentType
				: guessContentType(ext);
		String resolvedTitle = (title != null && !title.isBlank())
				? title.trim()
				: stripExtension(safeOriginal);

		VaultDocument doc = new VaultDocument();
		doc.setTitle(resolvedTitle);
		doc.setCategory(category != null ? category : DocumentCategory.OTHER);
		doc.setDocumentDate(documentDate != null ? documentDate : LocalDate.now(TimeZoneConfig.getZoneId()));
		doc.setExpiryDate(expiryDate);
		doc.setReminderDaysBefore(reminderDaysBefore != null ? Math.max(0, reminderDaysBefore) : 30);
		doc.setIssuer(trimToNull(issuer));
		doc.setTags(trimToNull(tags));
		doc.setNotes(trimToNull(notes));
		doc.setOriginalFilename(safeOriginal);
		doc.setStoredFilename(storedName);
		doc.setContentType(resolvedContentType);
		doc.setFileSize(bytes.length);
		doc.setSha256Hash(sha256Hex(bytes));

		if (contractId != null) {
			contractRepo.findById(contractId).ifPresent(doc::setContract);
		}
		if (carId != null) {
			carRepo.findById(carId).ifPresent(doc::setCar);
		}
		if (doctorId != null) {
			doctorRepo.findById(doctorId).ifPresent(doc::setDoctor);
		}
		if (appointmentId != null) {
			appointmentRepo.findById(appointmentId).ifPresent(doc::setAppointment);
		}
		if (courseId != null) {
			courseRepo.findById(courseId).ifPresent(doc::setCourse);
		}
		if (humanId != null) {
			humanRepo.findById(humanId).ifPresent(doc::setHuman);
		}
		return documentRepo.saveAndFlush(doc);
	}

	@Transactional
	public VaultDocument updateMetadata(
			UUID documentId,
			String title,
			DocumentCategory category,
			@Nullable LocalDate documentDate,
			@Nullable LocalDate expiryDate,
			int reminderDaysBefore,
			@Nullable String issuer,
			@Nullable String tags,
			@Nullable String notes) {
		VaultDocument doc = getDocument(documentId);
		if (title != null && !title.isBlank()) {
			doc.setTitle(title.trim());
		}
		doc.setCategory(category != null ? category : DocumentCategory.OTHER);
		doc.setDocumentDate(documentDate);
		doc.setExpiryDate(expiryDate);
		doc.setReminderDaysBefore(Math.max(0, reminderDaysBefore));
		doc.setIssuer(trimToNull(issuer));
		doc.setTags(trimToNull(tags));
		doc.setNotes(trimToNull(notes));
		return documentRepo.save(doc);
	}

	public VaultDocument getDocument(UUID documentId) {
		return documentRepo.findById(documentId)
				.orElseThrow(() -> new IllegalArgumentException("Vault document not found: " + documentId));
	}

	public List<VaultDocument> listDocuments(
			@Nullable DocumentCategory category,
			@Nullable String query,
			@Nullable String expiryFilter) {
		List<VaultDocument> base = category != null
				? documentRepo.findByCategoryOrderByDocumentDateDescCreatedAtDesc(category)
				: documentRepo.findAllByOrderByDocumentDateDescCreatedAtDesc();

		String needle = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
		String exp = expiryFilter != null ? expiryFilter.trim().toUpperCase(Locale.ROOT) : "";

		return base.stream()
				.filter(d -> {
					if ("EXPIRED".equals(exp)) {
						return d.isExpired();
					}
					if ("EXPIRING".equals(exp)) {
						return d.isExpired() || d.isExpiringSoon();
					}
					return true;
				})
				.filter(d -> {
					if (needle.isEmpty()) {
						return true;
					}
					return containsIgnoreCase(d.getTitle(), needle)
							|| containsIgnoreCase(d.getIssuer(), needle)
							|| containsIgnoreCase(d.getTags(), needle)
							|| containsIgnoreCase(d.getNotes(), needle)
							|| containsIgnoreCase(d.getOriginalFilename(), needle)
							|| containsIgnoreCase(d.getExtractedText(), needle);
				})
				.toList();
	}

	/**
	 * Returns documents that are already expired or within their reminder window (or optional override days).
	 */
	public List<VaultDocument> findExpiringDocuments(@Nullable Integer daysOverride) {
		LocalDate today = LocalDate.now(TimeZoneConfig.getZoneId());
		List<VaultDocument> withExpiry = documentRepo.findByExpiryDateNotNullOrderByExpiryDateAsc();
		return withExpiry.stream()
				.filter(d -> {
					LocalDate exp = d.getExpiryDate();
					if (exp == null) {
						return false;
					}
					int window = daysOverride != null ? Math.max(0, daysOverride) : d.getReminderDaysBefore();
					return !exp.isAfter(today.plusDays(window));
				})
				.toList();
	}

	public byte[] loadBytes(VaultDocument doc) throws IOException {
		Path targetPath = resolveSafePath(doc.getStoredFilename());
		if (!Files.exists(targetPath)) {
			throw new IOException("Vault document file not found on disk: " + doc.getStoredFilename());
		}
		return Files.readAllBytes(targetPath);
	}

	@Transactional
	public void deleteDocument(UUID documentId) throws IOException {
		VaultDocument doc = getDocument(documentId);
		Path targetPath = resolveSafePath(doc.getStoredFilename());
		documentRepo.delete(doc);
		Files.deleteIfExists(targetPath);
	}

	/**
	 * ADR 007 canonical path traversal defense.
	 */
	public Path resolveSafePath(String storedFilename) {
		if (storedFilename == null || storedFilename.isBlank()
				|| storedFilename.contains("..")
				|| storedFilename.contains("/")
				|| storedFilename.contains("\\")) {
			throw new SecurityException("Invalid vault document filename rejected: " + storedFilename);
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

	private static String stripExtension(String filename) {
		int dot = filename.lastIndexOf('.');
		return dot > 0 ? filename.substring(0, dot) : filename;
	}

	private static String guessContentType(String ext) {
		return switch (ext) {
			case ".pdf" -> "application/pdf";
			case ".jpg", ".jpeg" -> "image/jpeg";
			case ".png" -> "image/png";
			case ".webp" -> "image/webp";
			case ".heic" -> "image/heic";
			default -> "application/octet-stream";
		};
	}

	private static String sha256Hex(byte[] bytes) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(md.digest(bytes));
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 unavailable", ex);
		}
	}

	private static boolean containsIgnoreCase(@Nullable String field, String needleLower) {
		return field != null && field.toLowerCase(Locale.ROOT).contains(needleLower);
	}

	private static @Nullable String trimToNull(@Nullable String s) {
		if (s == null) {
			return null;
		}
		String trimmed = s.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}
}
