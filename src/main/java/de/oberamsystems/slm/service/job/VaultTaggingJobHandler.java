package de.oberamsystems.slm.service.job;

import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import de.oberamsystems.slm.model.VaultDocument;
import de.oberamsystems.slm.model.VaultDocumentRepository;
import de.oberamsystems.slm.model.VaultTaggingJob;
import de.oberamsystems.slm.model.VaultTaggingJobRepository;
import de.oberamsystems.slm.service.DocumentOcrService;
import de.oberamsystems.slm.service.DocumentOcrService.ExtractedVaultMetadata;
import de.oberamsystems.slm.service.VaultDocumentStorageService;

@Component
public class VaultTaggingJobHandler implements JobHandler<VaultTaggingJob> {

	private record Payload(UUID documentId, String filename, String contentType, boolean useAi) {
	}

	private final VaultTaggingJobRepository jobRepo;
	private final VaultDocumentRepository documentRepo;
	private final VaultDocumentStorageService storageService;
	private final DocumentOcrService ocrService;
	private final @Nullable PlatformTransactionManager transactionManager;

	public VaultTaggingJobHandler(
			VaultTaggingJobRepository jobRepo,
			VaultDocumentRepository documentRepo,
			VaultDocumentStorageService storageService,
			DocumentOcrService ocrService,
			@Nullable PlatformTransactionManager transactionManager) {
		this.jobRepo = jobRepo;
		this.documentRepo = documentRepo;
		this.storageService = storageService;
		this.ocrService = ocrService;
		this.transactionManager = transactionManager;
	}

	@Override
	public Class<VaultTaggingJob> getJobClass() {
		return VaultTaggingJob.class;
	}

	@Override
	public String getJobType() {
		return VaultTaggingJob.JOB_TYPE;
	}

	@Override
	public JobOutcome execute(UUID jobId) throws Exception {
		@Nullable Payload payload = loadPayload(jobId);
		if (payload == null) {
			throw new IllegalStateException("Vault document was deleted before auto-tagging started.");
		}
		VaultDocument doc = storageService.getDocument(payload.documentId());
		byte[] bytes = storageService.loadBytes(doc);

		// Run OCR & LLM extraction outside any DB transaction
		ExtractedVaultMetadata meta = ocrService.extractVaultMetadata(
				bytes, payload.contentType(), payload.filename(), payload.useAi());

		saveExtractedMetadata(jobId, payload.documentId(), meta);
		return JobOutcome.completed("Auto-tagged document via " + meta.extractionMode() + ".");
	}

	@Override
	public @Nullable String resolveResultUrl(VaultTaggingJob job) {
		return "/documents";
	}

	private @Nullable Payload loadPayload(UUID jobId) {
		if (transactionManager != null) {
			TransactionTemplate tx = new TransactionTemplate(transactionManager);
			tx.setReadOnly(true);
			Optional<Payload> opt = tx.execute(s -> Optional.ofNullable(extractPayload(jobId)));
			return opt != null ? opt.orElse(null) : null;
		}
		return extractPayload(jobId);
	}

	private @Nullable Payload extractPayload(UUID jobId) {
		VaultTaggingJob job = jobRepo.findWithDocumentById(jobId).orElse(null);
		if (job == null) {
			return null;
		}
		VaultDocument doc = job.getVaultDocument();
		UUID docId = doc != null ? doc.getId() : null;
		if (doc == null || docId == null) {
			return null;
		}
		return new Payload(docId, doc.getOriginalFilename(), doc.getContentType(), job.isUseAi());
	}

	private void saveExtractedMetadata(UUID jobId, UUID docId, ExtractedVaultMetadata meta) {
		Runnable saver = () -> {
			documentRepo.findById(docId).ifPresent(doc -> {
				if (meta.extractedText() != null && !meta.extractedText().isBlank()) {
					doc.setExtractedText(meta.extractedText());
				}
				if (meta.category() != null && doc.getCategory() == de.oberamsystems.slm.model.DocumentCategory.OTHER) {
					doc.setCategory(meta.category());
				}
				if (meta.issuer() != null && (doc.getIssuer() == null || doc.getIssuer().isBlank())) {
					doc.setIssuer(meta.issuer());
				}
				if (meta.documentDate() != null && doc.getDocumentDate() == null) {
					doc.setDocumentDate(meta.documentDate());
				}
				if (meta.expiryDate() != null && doc.getExpiryDate() == null) {
					doc.setExpiryDate(meta.expiryDate());
				}
				if (meta.tags() != null && (doc.getTags() == null || doc.getTags().isBlank())) {
					doc.setTags(meta.tags());
				}
				documentRepo.save(doc);
			});
			jobRepo.findById(jobId).ifPresent(j -> {
				j.setExtractionMode(meta.extractionMode());
				jobRepo.save(j);
			});
		};
		if (transactionManager != null) {
			new TransactionTemplate(transactionManager).executeWithoutResult(s -> saver.run());
		} else {
			saver.run();
		}
	}
}
