package de.oberamsystems.slm.model;

import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.jspecify.annotations.Nullable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "gift_account_mapping")
public class GiftAccountMapping {

	@Id
	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "direction", nullable = false, columnDefinition = "gift_direction")
	private GiftDirection direction;

	@Column(name = "account_full_name", nullable = false, columnDefinition = "TEXT")
	private String accountFullName = "";

	@Column(name = "default_payment_account_full_name", columnDefinition = "TEXT")
	private @Nullable String defaultPaymentAccountFullName;

	public GiftAccountMapping() {
	}

	public GiftAccountMapping(
			GiftDirection direction,
			String accountFullName,
			@Nullable String defaultPaymentAccountFullName) {
		this.direction = direction;
		this.accountFullName = accountFullName;
		this.defaultPaymentAccountFullName = defaultPaymentAccountFullName;
	}

	public GiftDirection getDirection() {
		return direction;
	}

	public void setDirection(GiftDirection direction) {
		this.direction = direction;
	}

	public String getAccountFullName() {
		return accountFullName;
	}

	public void setAccountFullName(String accountFullName) {
		this.accountFullName = accountFullName;
	}

	public @Nullable String getDefaultPaymentAccountFullName() {
		return defaultPaymentAccountFullName;
	}

	public void setDefaultPaymentAccountFullName(@Nullable String defaultPaymentAccountFullName) {
		this.defaultPaymentAccountFullName = defaultPaymentAccountFullName;
	}
}
