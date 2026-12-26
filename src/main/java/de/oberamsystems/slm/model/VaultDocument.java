package de.oberamsystems.slm.model;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.annotations.UuidGenerator.Style;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.jspecify.annotations.Nullable;

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

@Entity
@Table(name = "vault_document")
public class VaultDocument {

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@Column(name = "title", nullable = false, columnDefinition = "TEXT")
	private String title = "";

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "category", nullable = false)
	private DocumentCategory category = DocumentCategory.OTHER;

	@Column(name = "document_date")
	private @Nullable LocalDate documentDate;

	@Column(name = "expiry_date")
	private @Nullable LocalDate expiryDate;

	@Column(name = "reminder_days_before", nullable = false)
	private int reminderDaysBefore = 30;

	@Column(name = "issuer", columnDefinition = "TEXT")
	private @Nullable String issuer;

	@Column(name = "tags", columnDefinition = "TEXT")
	private @Nullable String tags;

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	@Column(name = "original_filename", nullable = false, columnDefinition = "TEXT")
	private String originalFilename = "";

	@Column(name = "stored_filename", nullable = false, unique = true, columnDefinition = "TEXT")
	private String storedFilename = "";

	@Column(name = "content_type", nullable = false, columnDefinition = "TEXT")
	private String contentType = "application/octet-stream";

	@Column(name = "file_size", nullable = false)
	private long fileSize;

	@Column(name = "sha256_hash", length = 64)
	private @Nullable String sha256Hash;

	@Column(name = "extracted_text", columnDefinition = "TEXT")
	private @Nullable String extractedText;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "contract_id")
	private @Nullable Contract contract;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "car_id")
	private @Nullable Car car;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "doctor_id")
	private @Nullable Doctor doctor;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "appointment_id")
	private @Nullable Appointment appointment;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "course_id")
	private @Nullable Course course;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "human_id")
	private @Nullable Human human;

	@Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	@Column(name = "updated_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime updatedAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	public VaultDocument() {
	}

	@PrePersist
	public void prePersist() {
		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		if (this.createdAt == null) {
			this.createdAt = now;
		}
		this.updatedAt = now;
		if (this.category == null) {
			this.category = DocumentCategory.OTHER;
		}
	}

	@PreUpdate
	public void preUpdate() {
		this.updatedAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());
	}

	public @Nullable Long getDaysUntilExpiry() {
		if (expiryDate == null) {
			return null;
		}
		return ChronoUnit.DAYS.between(LocalDate.now(TimeZoneConfig.getZoneId()), expiryDate);
	}

	public boolean isExpired() {
		Long days = getDaysUntilExpiry();
		return days != null && days < 0;
	}

	public boolean isExpiringSoon() {
		Long days = getDaysUntilExpiry();
		return days != null && days >= 0 && days <= reminderDaysBefore;
	}

	public boolean isImage() {
		return contentType != null && contentType.startsWith("image/");
	}

	public boolean isPdf() {
		return contentType != null && contentType.equalsIgnoreCase("application/pdf");
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public DocumentCategory getCategory() {
		return category;
	}

	public void setCategory(DocumentCategory category) {
		this.category = category != null ? category : DocumentCategory.OTHER;
	}

	public @Nullable LocalDate getDocumentDate() {
		return documentDate;
	}

	public void setDocumentDate(@Nullable LocalDate documentDate) {
		this.documentDate = documentDate;
	}

	public @Nullable LocalDate getExpiryDate() {
		return expiryDate;
	}

	public void setExpiryDate(@Nullable LocalDate expiryDate) {
		this.expiryDate = expiryDate;
	}

	public int getReminderDaysBefore() {
		return reminderDaysBefore;
	}

	public void setReminderDaysBefore(int reminderDaysBefore) {
		this.reminderDaysBefore = Math.max(0, reminderDaysBefore);
	}

	public @Nullable String getIssuer() {
		return issuer;
	}

	public void setIssuer(@Nullable String issuer) {
		this.issuer = issuer;
	}

	public @Nullable String getTags() {
		return tags;
	}

	public void setTags(@Nullable String tags) {
		this.tags = tags;
	}

	public @Nullable String getNotes() {
		return notes;
	}

	public void setNotes(@Nullable String notes) {
		this.notes = notes;
	}

	public String getOriginalFilename() {
		return originalFilename;
	}

	public void setOriginalFilename(String originalFilename) {
		this.originalFilename = originalFilename;
	}

	public String getStoredFilename() {
		return storedFilename;
	}

	public void setStoredFilename(String storedFilename) {
		this.storedFilename = storedFilename;
	}

	public String getContentType() {
		return contentType;
	}

	public void setContentType(String contentType) {
		this.contentType = contentType;
	}

	public long getFileSize() {
		return fileSize;
	}

	public void setFileSize(long fileSize) {
		this.fileSize = fileSize;
	}

	public @Nullable String getSha256Hash() {
		return sha256Hash;
	}

	public void setSha256Hash(@Nullable String sha256Hash) {
		this.sha256Hash = sha256Hash;
	}

	public @Nullable String getExtractedText() {
		return extractedText;
	}

	public void setExtractedText(@Nullable String extractedText) {
		this.extractedText = extractedText;
	}

	public @Nullable Contract getContract() {
		return contract;
	}

	public void setContract(@Nullable Contract contract) {
		this.contract = contract;
	}

	public @Nullable Car getCar() {
		return car;
	}

	public void setCar(@Nullable Car car) {
		this.car = car;
	}

	public @Nullable Doctor getDoctor() {
		return doctor;
	}

	public void setDoctor(@Nullable Doctor doctor) {
		this.doctor = doctor;
	}

	public @Nullable Appointment getAppointment() {
		return appointment;
	}

	public void setAppointment(@Nullable Appointment appointment) {
		this.appointment = appointment;
	}

	public @Nullable Course getCourse() {
		return course;
	}

	public void setCourse(@Nullable Course course) {
		this.course = course;
	}

	public @Nullable Human getHuman() {
		return human;
	}

	public void setHuman(@Nullable Human human) {
		this.human = human;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(OffsetDateTime createdAt) {
		this.createdAt = createdAt;
	}

	public OffsetDateTime getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(OffsetDateTime updatedAt) {
		this.updatedAt = updatedAt;
	}
}
