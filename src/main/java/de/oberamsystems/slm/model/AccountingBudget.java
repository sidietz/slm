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
@Table(name = "accounting_budget")
public class AccountingBudget {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private @Nullable UUID id;

	@ManyToOne(fetch = FetchType.EAGER)
	@JoinColumn(name = "account_id", nullable = false)
	private AccountingAccount account;

	@Column(name = "budget_year", nullable = false)
	private int budgetYear;

	@Column(name = "budget_month")
	private @Nullable Integer budgetMonth;

	@Column(name = "target_amount", nullable = false, precision = 14, scale = 2)
	private BigDecimal targetAmount = BigDecimal.ZERO;

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	public AccountingBudget() {
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public AccountingAccount getAccount() {
		return account;
	}

	public void setAccount(AccountingAccount account) {
		this.account = account;
	}

	public int getBudgetYear() {
		return budgetYear;
	}

	public void setBudgetYear(int budgetYear) {
		this.budgetYear = budgetYear;
	}

	public @Nullable Integer getBudgetMonth() {
		return budgetMonth;
	}

	public void setBudgetMonth(@Nullable Integer budgetMonth) {
		this.budgetMonth = budgetMonth;
	}

	public BigDecimal getTargetAmount() {
		return targetAmount;
	}

	public void setTargetAmount(BigDecimal targetAmount) {
		this.targetAmount = targetAmount;
	}

	public @Nullable String getNotes() {
		return notes;
	}

	public void setNotes(@Nullable String notes) {
		this.notes = notes;
	}
}
