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
@Table(name = "vault_tagging_job")
@DiscriminatorValue(VaultTaggingJob.JOB_TYPE)
public class VaultTaggingJob extends Job {

	public static final String JOB_TYPE = "VAULT_TAGGING";

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "vault_document_id", nullable = false)
	private @Nullable VaultDocument vaultDocument;

	@Column(name = "use_ai", nullable = false)
	private boolean useAi = true;

	@Column(name = "extraction_mode", length = 30)
	private @Nullable String extractionMode;

	public VaultTaggingJob() {
		super();
		setQueueName(Job.QUEUE_LLM);
	}

	@Override
	public String getJobTypeKey() {
		return JOB_TYPE;
	}

	public @Nullable VaultDocument getVaultDocument() {
		return vaultDocument;
	}

	public void setVaultDocument(@Nullable VaultDocument vaultDocument) {
		this.vaultDocument = vaultDocument;
	}

	public boolean isUseAi() {
		return useAi;
	}

	public void setUseAi(boolean useAi) {
		this.useAi = useAi;
	}

	public @Nullable String getExtractionMode() {
		return extractionMode;
	}

	public void setExtractionMode(@Nullable String extractionMode) {
		this.extractionMode = extractionMode;
	}
}
