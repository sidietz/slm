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
import org.springframework.format.annotation.DateTimeFormat;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "gift")
public class Gift {

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@Column(name = "title", nullable = false, columnDefinition = "TEXT")
	private String title = "";

	@Column(name = "description", columnDefinition = "TEXT")
	private @Nullable String description;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "direction", nullable = false)
	private GiftDirection direction = GiftDirection.GIVEN;

	@ManyToOne(fetch = FetchType.EAGER)
	@JoinColumn(name = "human_id", nullable = false)
	private @Nullable Human human;

	@ManyToOne(fetch = FetchType.EAGER)
	@JoinColumn(name = "human_event_id")
	private @Nullable HumanEvent humanEvent;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "occasion", nullable = false)
	private GiftOccasion occasion = GiftOccasion.OTHER;

	@Column(name = "occasion_year")
	private @Nullable Integer occasionYear;

	@Column(name = "occasion_date", columnDefinition = "DATE")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate occasionDate;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "status", nullable = false)
	private GiftStatus status = GiftStatus.IDEA;

	@Column(name = "price", precision = 10, scale = 2)
	private @Nullable BigDecimal price;

	@Column(name = "budget", precision = 10, scale = 2)
	private @Nullable BigDecimal budget;

	@ManyToOne(fetch = FetchType.EAGER)
	@JoinColumn(name = "vendor_id")
	private @Nullable Vendor vendor;

	@Column(name = "purchase_date", columnDefinition = "DATE")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate purchaseDate;

	@Column(name = "url", columnDefinition = "TEXT")
	private @Nullable String url;

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "accounting_transaction_id")
	private @Nullable AccountingTransaction accountingTransaction;

	@Column(name = "created_at", columnDefinition = "TIMESTAMPTZ", insertable = false, updatable = false)
	private @Nullable OffsetDateTime createdAt;

	public Gift() {
	}

	public Gift(String title, Human human, GiftOccasion occasion, @Nullable Integer occasionYear) {
		this.title = title;
		this.human = human;
		this.occasion = occasion;
		this.occasionYear = occasionYear;
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public @Nullable String getDescription() {
		return description;
	}

	public void setDescription(@Nullable String description) {
		this.description = description;
	}

	public GiftDirection getDirection() {
		return direction;
	}

	public void setDirection(GiftDirection direction) {
		this.direction = direction != null ? direction : GiftDirection.GIVEN;
	}

	public @Nullable Human getHuman() {
		return human;
	}

	public void setHuman(@Nullable Human human) {
		this.human = human;
	}

	public @Nullable HumanEvent getHumanEvent() {
		return humanEvent;
	}

	public void setHumanEvent(@Nullable HumanEvent humanEvent) {
		this.humanEvent = humanEvent;
	}

	public GiftOccasion getOccasion() {
		return occasion;
	}

	public void setOccasion(GiftOccasion occasion) {
		this.occasion = occasion != null ? occasion : GiftOccasion.OTHER;
	}

	public @Nullable Integer getOccasionYear() {
		return occasionYear;
	}

	public void setOccasionYear(@Nullable Integer occasionYear) {
		this.occasionYear = occasionYear;
	}

	public @Nullable LocalDate getOccasionDate() {
		return occasionDate;
	}

	public void setOccasionDate(@Nullable LocalDate occasionDate) {
		this.occasionDate = occasionDate;
	}

	public GiftStatus getStatus() {
		return status;
	}

	public void setStatus(GiftStatus status) {
		this.status = status != null ? status : GiftStatus.IDEA;
	}

	public @Nullable BigDecimal getPrice() {
		return price;
	}

	public void setPrice(@Nullable BigDecimal price) {
		this.price = price;
	}

	public @Nullable BigDecimal getBudget() {
		return budget;
	}

	public void setBudget(@Nullable BigDecimal budget) {
		this.budget = budget;
	}

	public @Nullable Vendor getVendor() {
		return vendor;
	}

	public void setVendor(@Nullable Vendor vendor) {
		this.vendor = vendor;
	}

	public @Nullable LocalDate getPurchaseDate() {
		return purchaseDate;
	}

	public void setPurchaseDate(@Nullable LocalDate purchaseDate) {
		this.purchaseDate = purchaseDate;
	}

	public @Nullable String getUrl() {
		return url;
	}

	public void setUrl(@Nullable String url) {
		this.url = url;
	}

	public @Nullable String getNotes() {
		return notes;
	}

	public void setNotes(@Nullable String notes) {
		this.notes = notes;
	}

	public @Nullable AccountingTransaction getAccountingTransaction() {
		return accountingTransaction;
	}

	public void setAccountingTransaction(@Nullable AccountingTransaction accountingTransaction) {
		this.accountingTransaction = accountingTransaction;
	}

	public @Nullable OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(@Nullable OffsetDateTime createdAt) {
		this.createdAt = createdAt;
	}
}
