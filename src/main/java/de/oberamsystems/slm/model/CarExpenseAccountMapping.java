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
@Table(name = "car_expense_account_mapping")
public class CarExpenseAccountMapping {

	@Id
	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "expense_type", nullable = false, columnDefinition = "car_expense_type")
	private CarExpenseType expenseType;

	@Column(name = "account_full_name", nullable = false, columnDefinition = "TEXT")
	private String accountFullName = "";

	@Column(name = "default_payment_account_full_name", columnDefinition = "TEXT")
	private @Nullable String defaultPaymentAccountFullName;

	public CarExpenseAccountMapping() {
	}

	public CarExpenseAccountMapping(
			CarExpenseType expenseType,
			String accountFullName,
			@Nullable String defaultPaymentAccountFullName) {
		this.expenseType = expenseType;
		this.accountFullName = accountFullName;
		this.defaultPaymentAccountFullName = defaultPaymentAccountFullName;
	}

	public CarExpenseType getExpenseType() {
		return expenseType;
	}

	public void setExpenseType(CarExpenseType expenseType) {
		this.expenseType = expenseType;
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
