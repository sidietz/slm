package de.oberamsystems.slm.model;

import org.jspecify.annotations.Nullable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "refueling_account_mapping")
public class RefuelingAccountMapping {

	public static final String DEFAULT_KEY = "DEFAULT";

	@Id
	@Column(name = "mapping_key", nullable = false, columnDefinition = "TEXT")
	private String mappingKey = DEFAULT_KEY;

	@Column(name = "account_full_name", nullable = false, columnDefinition = "TEXT")
	private String accountFullName = "";

	@Column(name = "default_payment_account_full_name", columnDefinition = "TEXT")
	private @Nullable String defaultPaymentAccountFullName;

	public RefuelingAccountMapping() {
	}

	public RefuelingAccountMapping(
			String mappingKey,
			String accountFullName,
			@Nullable String defaultPaymentAccountFullName) {
		this.mappingKey = mappingKey;
		this.accountFullName = accountFullName;
		this.defaultPaymentAccountFullName = defaultPaymentAccountFullName;
	}

	public String getMappingKey() {
		return mappingKey;
	}

	public void setMappingKey(String mappingKey) {
		this.mappingKey = mappingKey;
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
