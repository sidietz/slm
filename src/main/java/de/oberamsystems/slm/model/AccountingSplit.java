package de.oberamsystems.slm.model;

import java.math.BigDecimal;
import java.util.UUID;

import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.jspecify.annotations.Nullable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "accounting_split")
public class AccountingSplit {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private @Nullable UUID id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "transaction_id", nullable = false)
	private @Nullable AccountingTransaction transaction;

	@ManyToOne(fetch = FetchType.EAGER)
	@JoinColumn(name = "account_id", nullable = false)
	private AccountingAccount account;

	@Column(name = "amount", nullable = false, precision = 14, scale = 2)
	private BigDecimal amount = BigDecimal.ZERO;

	@Column(name = "native_amount", precision = 14, scale = 2)
	private @Nullable BigDecimal nativeAmount;

	@Column(name = "exchange_rate", nullable = false, precision = 12, scale = 6)
	private BigDecimal exchangeRate = BigDecimal.ONE;

	@Column(name = "memo", columnDefinition = "TEXT")
	private @Nullable String memo;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "reconcile_state", nullable = false, columnDefinition = "reconcile_state")
	private ReconcileState reconcileState = ReconcileState.NEW;

	@Column(name = "tax_relevant", nullable = false)
	private boolean taxRelevant = false;

	public AccountingSplit() {
	}

	public AccountingSplit(AccountingAccount account, BigDecimal amount, @Nullable String memo) {
		this.account = account;
		this.amount = amount;
		this.memo = memo;
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public @Nullable AccountingTransaction getTransaction() {
		return transaction;
	}

	public void setTransaction(@Nullable AccountingTransaction transaction) {
		this.transaction = transaction;
	}

	public AccountingAccount getAccount() {
		return account;
	}

	public void setAccount(AccountingAccount account) {
		this.account = account;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public void setAmount(BigDecimal amount) {
		this.amount = amount;
	}

	public @Nullable BigDecimal getNativeAmount() {
		return nativeAmount;
	}

	public void setNativeAmount(@Nullable BigDecimal nativeAmount) {
		this.nativeAmount = nativeAmount;
	}

	public BigDecimal getExchangeRate() {
		return exchangeRate;
	}

	public void setExchangeRate(BigDecimal exchangeRate) {
		this.exchangeRate = exchangeRate;
	}

	public @Nullable String getMemo() {
		return memo;
	}

	public void setMemo(@Nullable String memo) {
		this.memo = memo;
	}

	public ReconcileState getReconcileState() {
		return reconcileState;
	}

	public void setReconcileState(ReconcileState reconcileState) {
		this.reconcileState = reconcileState;
	}

	public boolean isTaxRelevant() {
		return taxRelevant;
	}

	public void setTaxRelevant(boolean taxRelevant) {
		this.taxRelevant = taxRelevant;
	}
}
