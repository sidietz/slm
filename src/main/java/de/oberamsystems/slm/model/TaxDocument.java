package de.oberamsystems.slm.model;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.jspecify.annotations.Nullable;

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "tax_document")
public class TaxDocument {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@OneToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "tax_item_id", referencedColumnName = "id", nullable = false)
	private @Nullable TaxItem taxItem;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "document_type", nullable = false, columnDefinition = "tax_document_type")
	private TaxDocumentType documentType = TaxDocumentType.INVOICE;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "accounting_attachment_id", referencedColumnName = "id")
	private @Nullable AccountingAttachment accountingAttachment;

	@Column(name = "original_filename", columnDefinition = "TEXT")
	private @Nullable String originalFilename;

	@Column(name = "stored_filename", unique = true, columnDefinition = "TEXT")
	private @Nullable String storedFilename;

	@Column(name = "content_type", columnDefinition = "TEXT")
	private @Nullable String contentType;

	@Column(name = "file_size")
	private @Nullable Long fileSize;

	@Column(name = "uploaded_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime uploadedAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	public TaxDocument() {
	}

	@PrePersist
	public void prePersist() {
		if (uploadedAt == null) {
			uploadedAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		}
	}

	public @Nullable UUID getId() { return id; }
	public void setId(@Nullable UUID id) { this.id = id; }

	public @Nullable TaxItem getTaxItem() { return taxItem; }
	public void setTaxItem(@Nullable TaxItem taxItem) { this.taxItem = taxItem; }

	public TaxDocumentType getDocumentType() { return documentType; }
	public void setDocumentType(TaxDocumentType documentType) { this.documentType = documentType; }

	public @Nullable AccountingAttachment getAccountingAttachment() { return accountingAttachment; }
	public void setAccountingAttachment(@Nullable AccountingAttachment accountingAttachment) { this.accountingAttachment = accountingAttachment; }

	public @Nullable String getOriginalFilename() { return originalFilename; }
	public void setOriginalFilename(@Nullable String originalFilename) { this.originalFilename = originalFilename; }

	public @Nullable String getStoredFilename() { return storedFilename; }
	public void setStoredFilename(@Nullable String storedFilename) { this.storedFilename = storedFilename; }

	public @Nullable String getContentType() { return contentType; }
	public void setContentType(@Nullable String contentType) { this.contentType = contentType; }

	public @Nullable Long getFileSize() { return fileSize; }
	public void setFileSize(@Nullable Long fileSize) { this.fileSize = fileSize; }

	public OffsetDateTime getUploadedAt() { return uploadedAt; }
	public void setUploadedAt(OffsetDateTime uploadedAt) { this.uploadedAt = uploadedAt; }
}
