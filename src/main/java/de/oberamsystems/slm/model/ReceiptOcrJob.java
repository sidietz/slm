package de.oberamsystems.slm.model;

import org.jspecify.annotations.Nullable;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "receipt_ocr_job")
@DiscriminatorValue(ReceiptOcrJob.JOB_TYPE)
public class ReceiptOcrJob extends Job {

	public static final String JOB_TYPE = "RECEIPT_OCR";

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "vault_document_id", nullable = false)
	private @Nullable VaultDocument vaultDocument;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "receipt_draft_id", nullable = false)
	private @Nullable ReceiptOcrDraft receiptDraft;

	@Column(name = "use_ai", nullable = false)
	private boolean useAi = true;

	@Column(name = "extraction_mode", length = 30)
	private @Nullable String extractionMode;

	@Column(name = "extracted_line_item_count")
	private @Nullable Integer extractedLineItemCount;

	public ReceiptOcrJob() {
		super();
		setQueueName(Job.QUEUE_LLM);
	}

	@Override
	public String getJobTypeKey() {
		return JOB_TYPE;
	}

	public @Nullable VaultDocument getVaultDocument() { return vaultDocument; }
	public void setVaultDocument(@Nullable VaultDocument vaultDocument) { this.vaultDocument = vaultDocument; }
	public @Nullable ReceiptOcrDraft getReceiptDraft() { return receiptDraft; }
	public void setReceiptDraft(@Nullable ReceiptOcrDraft receiptDraft) { this.receiptDraft = receiptDraft; }
	public boolean isUseAi() { return useAi; }
	public void setUseAi(boolean useAi) { this.useAi = useAi; }
	public @Nullable String getExtractionMode() { return extractionMode; }
	public void setExtractionMode(@Nullable String extractionMode) { this.extractionMode = extractionMode; }
	public @Nullable Integer getExtractedLineItemCount() { return extractedLineItemCount; }
	public void setExtractedLineItemCount(@Nullable Integer extractedLineItemCount) { this.extractedLineItemCount = extractedLineItemCount; }
}
