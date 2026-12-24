package de.oberamsystems.slm.model;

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
@Table(name = "accounting_account")
public class AccountingAccount {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private @Nullable UUID id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "book_id", nullable = false)
	private AccountingBook book;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "parent_id", referencedColumnName = "id")
	private @Nullable AccountingAccount parent;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "account_type", nullable = false, columnDefinition = "account_type")
	private AccountType accountType = AccountType.EXPENSE;

	@Column(name = "name", nullable = false, columnDefinition = "TEXT")
	private String name = "";

	@Column(name = "full_name", nullable = false, columnDefinition = "TEXT")
	private String fullName = "";

	@Column(name = "code", columnDefinition = "TEXT")
	private @Nullable String code;

	@Column(name = "description", columnDefinition = "TEXT")
	private @Nullable String description;

	@Column(name = "color", columnDefinition = "TEXT")
	private @Nullable String color;

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	@Column(name = "currency", nullable = false, columnDefinition = "TEXT")
	private String currency = "EUR";

	@Column(name = "namespace", nullable = false, columnDefinition = "TEXT")
	private String namespace = "CURRENCY";

	@Column(name = "hidden", nullable = false)
	private boolean hidden = false;

	@Column(name = "tax_related", nullable = false)
	private boolean taxRelated = false;

	@Column(name = "placeholder", nullable = false)
	private boolean placeholder = false;

	@Column(name = "exclude_from_purchases", nullable = false)
	private boolean excludeFromPurchases = false;

	public AccountingAccount() {
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public AccountingBook getBook() {
		return book;
	}

	public void setBook(AccountingBook book) {
		this.book = book;
	}

	public @Nullable AccountingAccount getParent() {
		return parent;
	}

	public void setParent(@Nullable AccountingAccount parent) {
		this.parent = parent;
	}

	public AccountType getAccountType() {
		return accountType;
	}

	public void setAccountType(AccountType accountType) {
		this.accountType = accountType;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getFullName() {
		return fullName;
	}

	public void setFullName(String fullName) {
		this.fullName = fullName;
	}

	public @Nullable String getCode() {
		return code;
	}

	public void setCode(@Nullable String code) {
		this.code = code;
	}

	public @Nullable String getDescription() {
		return description;
	}

	public void setDescription(@Nullable String description) {
		this.description = description;
	}

	public @Nullable String getColor() {
		return color;
	}

	public void setColor(@Nullable String color) {
		this.color = color;
	}

	public @Nullable String getNotes() {
		return notes;
	}

	public void setNotes(@Nullable String notes) {
		this.notes = notes;
	}

	public String getCurrency() {
		return currency;
	}

	public void setCurrency(String currency) {
		this.currency = currency;
	}

	public String getNamespace() {
		return namespace;
	}

	public void setNamespace(String namespace) {
		this.namespace = namespace;
	}

	public boolean isHidden() {
		return hidden;
	}

	public void setHidden(boolean hidden) {
		this.hidden = hidden;
	}

	public boolean isTaxRelated() {
		return taxRelated;
	}

	public void setTaxRelated(boolean taxRelated) {
		this.taxRelated = taxRelated;
	}

	public boolean isPlaceholder() {
		return placeholder;
	}

	public void setPlaceholder(boolean placeholder) {
		this.placeholder = placeholder;
	}

	public boolean isExcludeFromPurchases() {
		return excludeFromPurchases;
	}

	public void setExcludeFromPurchases(boolean excludeFromPurchases) {
		this.excludeFromPurchases = excludeFromPurchases;
	}

	public int getDepth() {
		if (fullName == null || fullName.isEmpty()) {
			return 0;
		}
		int count = 0;
		for (int i = 0; i < fullName.length(); i++) {
			if (fullName.charAt(i) == ':') {
				count++;
			}
		}
		return count;
	}
}
