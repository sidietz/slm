package de.oberamsystems.slm.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;

import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.jspecify.annotations.Nullable;

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

@Entity
@Table(name = "tax_item")
public class TaxItem {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@Column(name = "tax_year", nullable = false)
	private int taxYear = LocalDate.now(TimeZoneConfig.getZoneId()).getYear();

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "direction", nullable = false, columnDefinition = "tax_item_direction")
	private TaxItemDirection direction = TaxItemDirection.EXPENSE;

	@OneToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "accounting_split_id", referencedColumnName = "id")
	private @Nullable AccountingSplit accountingSplit;

	@Column(name = "entry_date", nullable = false)
	private LocalDate entryDate = LocalDate.now(TimeZoneConfig.getZoneId());

	@Column(name = "amount", nullable = false, precision = 14, scale = 2)
	private BigDecimal amount = BigDecimal.ZERO;

	@Column(name = "deductible_pct", nullable = false, precision = 5, scale = 2)
	private BigDecimal deductiblePct = new BigDecimal("100.00");

	@Column(name = "anlage_code", nullable = false, columnDefinition = "TEXT")
	private String anlageCode = TaxAnlageCode.UNASSIGNED.name();

	@Column(name = "category_code", nullable = false, columnDefinition = "TEXT")
	private String categoryCode = "UNCATEGORIZED";

	@Column(name = "subcategory_code", nullable = false, columnDefinition = "TEXT")
	private String subcategoryCode = "OTHER";

	@Column(name = "description", nullable = false, columnDefinition = "TEXT")
	private String description = "";

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	public TaxItem() {
	}

	public BigDecimal getEffectiveAmount() {
		return amount.multiply(deductiblePct)
				.divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
	}

	@Transient
	public boolean isUncategorized() {
		return TaxAnlageCode.UNASSIGNED.name().equals(anlageCode);
	}

	public @Nullable UUID getId() { return id; }
	public void setId(@Nullable UUID id) { this.id = id; }

	public int getTaxYear() { return taxYear; }
	public void setTaxYear(int taxYear) { this.taxYear = taxYear; }

	public TaxItemDirection getDirection() { return direction; }
	public void setDirection(TaxItemDirection direction) { this.direction = direction; }

	public @Nullable AccountingSplit getAccountingSplit() { return accountingSplit; }
	public void setAccountingSplit(@Nullable AccountingSplit accountingSplit) { this.accountingSplit = accountingSplit; }

	public LocalDate getEntryDate() { return entryDate; }
	public void setEntryDate(LocalDate entryDate) { this.entryDate = entryDate; }

	public BigDecimal getAmount() { return amount; }
	public void setAmount(BigDecimal amount) { this.amount = amount; }

	public BigDecimal getDeductiblePct() { return deductiblePct; }
	public void setDeductiblePct(BigDecimal deductiblePct) { this.deductiblePct = deductiblePct; }

	public String getAnlageCode() { return anlageCode; }
	public void setAnlageCode(String anlageCode) { this.anlageCode = anlageCode; }

	public String getCategoryCode() { return categoryCode; }
	public void setCategoryCode(String categoryCode) { this.categoryCode = categoryCode; }

	public String getSubcategoryCode() { return subcategoryCode; }
	public void setSubcategoryCode(String subcategoryCode) { this.subcategoryCode = subcategoryCode; }

	public String getDescription() { return description; }
	public void setDescription(String description) { this.description = description; }

	public @Nullable String getNotes() { return notes; }
	public void setNotes(@Nullable String notes) { this.notes = notes; }
}
