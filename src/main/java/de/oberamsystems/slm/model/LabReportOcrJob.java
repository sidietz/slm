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
@Table(name = "lab_report_ocr_job")
@DiscriminatorValue(LabReportOcrJob.JOB_TYPE)
public class LabReportOcrJob extends Job {

	public static final String JOB_TYPE = "LAB_REPORT_OCR";

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "vault_document_id", nullable = false)
	private @Nullable VaultDocument vaultDocument;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "lab_report_id", nullable = false)
	private @Nullable LabReport labReport;

	@Column(name = "use_ai", nullable = false)
	private boolean useAi = true;

	@Column(name = "extraction_mode", length = 30)
	private @Nullable String extractionMode;

	@Column(name = "extracted_result_count")
	private @Nullable Integer extractedResultCount;

	public LabReportOcrJob() {
		super();
		setQueueName(Job.QUEUE_LLM);
	}

	@Override
	public String getJobTypeKey() {
		return JOB_TYPE;
	}

	public @Nullable VaultDocument getVaultDocument() { return vaultDocument; }
	public void setVaultDocument(@Nullable VaultDocument vaultDocument) { this.vaultDocument = vaultDocument; }
	public @Nullable LabReport getLabReport() { return labReport; }
	public void setLabReport(@Nullable LabReport labReport) { this.labReport = labReport; }
	public boolean isUseAi() { return useAi; }
	public void setUseAi(boolean useAi) { this.useAi = useAi; }
	public @Nullable String getExtractionMode() { return extractionMode; }
	public void setExtractionMode(@Nullable String extractionMode) { this.extractionMode = extractionMode; }
	public @Nullable Integer getExtractedResultCount() { return extractedResultCount; }
	public void setExtractedResultCount(@Nullable Integer extractedResultCount) { this.extractedResultCount = extractedResultCount; }
}
