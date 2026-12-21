package de.oberamsystems.slm.model;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingAttachmentRepository extends JpaRepository<AccountingAttachment, UUID> {

	List<AccountingAttachment> findByTransactionIdOrderByUploadedAtDesc(UUID transactionId);
}
