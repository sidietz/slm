package de.oberamsystems.slm.model;

import java.math.BigDecimal;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;
import org.jspecify.annotations.Nullable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "accounting_template_line")
public class AccountingTemplateLine {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private @Nullable UUID id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "template_id", nullable = false)
	private @Nullable AccountingTemplate template;

	@ManyToOne(fetch = FetchType.EAGER)
	@JoinColumn(name = "account_id", nullable = false)
	private AccountingAccount account;

	@Column(name = "line_order", nullable = false)
	private int lineOrder = 0;

	@Column(name = "percentage", precision = 7, scale = 4)
	private @Nullable BigDecimal percentage;

	@Column(name = "fixed_amount", precision = 14, scale = 2)
	private @Nullable BigDecimal fixedAmount;

	@Column(name = "memo", columnDefinition = "TEXT")
	private @Nullable String memo;

	public AccountingTemplateLine() {
	}

	public AccountingTemplateLine(AccountingAccount account, @Nullable BigDecimal percentage,
			@Nullable BigDecimal fixedAmount, @Nullable String memo) {
		this.account = account;
		this.percentage = percentage;
		this.fixedAmount = fixedAmount;
		this.memo = memo;
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public @Nullable AccountingTemplate getTemplate() {
		return template;
	}

	public void setTemplate(@Nullable AccountingTemplate template) {
		this.template = template;
	}

	public AccountingAccount getAccount() {
		return account;
	}

	public void setAccount(AccountingAccount account) {
		this.account = account;
	}

	public int getLineOrder() {
		return lineOrder;
	}

	public void setLineOrder(int lineOrder) {
		this.lineOrder = lineOrder;
	}

	public @Nullable BigDecimal getPercentage() {
		return percentage;
	}

	public void setPercentage(@Nullable BigDecimal percentage) {
		this.percentage = percentage;
	}

	public @Nullable BigDecimal getFixedAmount() {
		return fixedAmount;
	}

	public void setFixedAmount(@Nullable BigDecimal fixedAmount) {
		this.fixedAmount = fixedAmount;
	}

	public @Nullable String getMemo() {
		return memo;
	}

	public void setMemo(@Nullable String memo) {
		this.memo = memo;
	}
}
