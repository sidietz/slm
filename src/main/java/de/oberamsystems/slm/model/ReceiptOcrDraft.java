package de.oberamsystems.slm.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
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
import jakarta.persistence.Table;

@Entity
@Table(name = "receipt_ocr_draft")
public class ReceiptOcrDraft {

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "vault_document_id", nullable = false)
	private @Nullable VaultDocument vaultDocument;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "status", nullable = false)
	private ReceiptDraftStatus status = ReceiptDraftStatus.QUEUED;

	@Column(name = "merchant_name", columnDefinition = "TEXT")
	private @Nullable String merchantName;

	@Column(name = "receipt_date")
	private @Nullable LocalDate receiptDate;

	@Column(name = "currency", nullable = false, length = 10)
	private String currency = "EUR";

	@Column(name = "total_amount", precision = 14, scale = 2)
	private @Nullable BigDecimal totalAmount;

	@Column(name = "vat_amount", precision = 14, scale = 2)
	private @Nullable BigDecimal vatAmount;

	@Column(name = "vat_rate_pct", precision = 5, scale = 2)
	private @Nullable BigDecimal vatRatePct;

	@Column(name = "line_items_json", columnDefinition = "TEXT")
	private @Nullable String lineItemsJson;

	@Column(name = "suggested_expense_account", columnDefinition = "TEXT")
	private @Nullable String suggestedExpenseAccount;

	@Column(name = "suggested_payment_account", columnDefinition = "TEXT")
	private @Nullable String suggestedPaymentAccount;

	@Column(name = "matched_rule_name", columnDefinition = "TEXT")
	private @Nullable String matchedRuleName;

	@Column(name = "target_domain", nullable = false, length = 20)
	private String targetDomain = "ACCOUNTING";

	@Column(name = "tax_relevant", nullable = false)
	private boolean taxRelevant = false;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "booked_transaction_id")
	private @Nullable AccountingTransaction bookedTransaction;

	@Column(name = "error_message", columnDefinition = "TEXT")
	private @Nullable String errorMessage;

	@Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	public ReceiptOcrDraft() {
	}

	@PrePersist
	public void prePersist() {
		if (this.createdAt == null) {
			this.createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		}
		if (this.status == null) {
			this.status = ReceiptDraftStatus.QUEUED;
		}
		if (this.currency == null || this.currency.isBlank()) {
			this.currency = "EUR";
		}
		if (this.targetDomain == null || this.targetDomain.isBlank()) {
			this.targetDomain = "ACCOUNTING";
		}
	}

	public @Nullable UUID getId() { return id; }
	public void setId(@Nullable UUID id) { this.id = id; }
	public @Nullable VaultDocument getVaultDocument() { return vaultDocument; }
	public void setVaultDocument(@Nullable VaultDocument vaultDocument) { this.vaultDocument = vaultDocument; }
	public ReceiptDraftStatus getStatus() { return status; }
	public void setStatus(ReceiptDraftStatus status) { this.status = status != null ? status : ReceiptDraftStatus.QUEUED; }
	public @Nullable String getMerchantName() { return merchantName; }
	public void setMerchantName(@Nullable String merchantName) { this.merchantName = merchantName; }
	public @Nullable LocalDate getReceiptDate() { return receiptDate; }
	public void setReceiptDate(@Nullable LocalDate receiptDate) { this.receiptDate = receiptDate; }
	public String getCurrency() { return currency; }
	public void setCurrency(String currency) { this.currency = currency; }
	public @Nullable BigDecimal getTotalAmount() { return totalAmount; }
	public void setTotalAmount(@Nullable BigDecimal totalAmount) { this.totalAmount = totalAmount; }
	public @Nullable BigDecimal getVatAmount() { return vatAmount; }
	public void setVatAmount(@Nullable BigDecimal vatAmount) { this.vatAmount = vatAmount; }
	public @Nullable BigDecimal getVatRatePct() { return vatRatePct; }
	public void setVatRatePct(@Nullable BigDecimal vatRatePct) { this.vatRatePct = vatRatePct; }
	public @Nullable String getLineItemsJson() { return lineItemsJson; }
	public void setLineItemsJson(@Nullable String lineItemsJson) { this.lineItemsJson = lineItemsJson; }
	public @Nullable String getSuggestedExpenseAccount() { return suggestedExpenseAccount; }
	public void setSuggestedExpenseAccount(@Nullable String suggestedExpenseAccount) { this.suggestedExpenseAccount = suggestedExpenseAccount; }
	public @Nullable String getSuggestedPaymentAccount() { return suggestedPaymentAccount; }
	public void setSuggestedPaymentAccount(@Nullable String suggestedPaymentAccount) { this.suggestedPaymentAccount = suggestedPaymentAccount; }
	public @Nullable String getMatchedRuleName() { return matchedRuleName; }
	public void setMatchedRuleName(@Nullable String matchedRuleName) { this.matchedRuleName = matchedRuleName; }
	public String getTargetDomain() { return targetDomain; }
	public void setTargetDomain(String targetDomain) { this.targetDomain = targetDomain; }
	public boolean isTaxRelevant() { return taxRelevant; }
	public void setTaxRelevant(boolean taxRelevant) { this.taxRelevant = taxRelevant; }
	public @Nullable AccountingTransaction getBookedTransaction() { return bookedTransaction; }
	public void setBookedTransaction(@Nullable AccountingTransaction bookedTransaction) { this.bookedTransaction = bookedTransaction; }
	public @Nullable String getErrorMessage() { return errorMessage; }
	public void setErrorMessage(@Nullable String errorMessage) { this.errorMessage = errorMessage; }
	public OffsetDateTime getCreatedAt() { return createdAt; }
	public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
