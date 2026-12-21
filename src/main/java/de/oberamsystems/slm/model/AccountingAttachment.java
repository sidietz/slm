package de.oberamsystems.slm.model;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;
import org.jspecify.annotations.Nullable;

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "accounting_attachment")
public class AccountingAttachment {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private @Nullable UUID id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "transaction_id", nullable = false)
	private AccountingTransaction transaction;

	@Column(name = "original_filename", nullable = false, columnDefinition = "TEXT")
	private String originalFilename = "";

	@Column(name = "stored_filename", nullable = false, unique = true, columnDefinition = "TEXT")
	private String storedFilename = "";

	@Column(name = "content_type", nullable = false, columnDefinition = "TEXT")
	private String contentType = "application/octet-stream";

	@Column(name = "file_size", nullable = false)
	private long fileSize;

	@Column(name = "uploaded_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime uploadedAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	public AccountingAttachment() {
	}

	@PrePersist
	public void prePersist() {
		if (uploadedAt == null) {
			uploadedAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		}
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public AccountingTransaction getTransaction() {
		return transaction;
	}

	public void setTransaction(AccountingTransaction transaction) {
		this.transaction = transaction;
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

	public OffsetDateTime getUploadedAt() {
		return uploadedAt;
	}

	public void setUploadedAt(OffsetDateTime uploadedAt) {
		this.uploadedAt = uploadedAt;
	}
}
