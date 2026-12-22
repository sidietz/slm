package de.oberamsystems.slm.model;

import java.math.BigDecimal;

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
@Table(name = "tax_declaration")
public class TaxDeclaration {

	@Id
	@Column(name = "tax_year")
	private Integer taxYear = 2026;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "filing_status", nullable = false, columnDefinition = "tax_filing_status")
	private TaxFilingStatus filingStatus = TaxFilingStatus.SINGLE;

	@Column(name = "federal_state", nullable = false, columnDefinition = "TEXT")
	private String federalState = "BY";

	@Column(name = "church_tax", nullable = false)
	private boolean churchTax = false;

	@Column(name = "children_count", nullable = false)
	private short childrenCount = 0;

	@Column(name = "kindergeld_received", nullable = false, precision = 12, scale = 2)
	private BigDecimal kindergeldReceived = BigDecimal.ZERO;

	@Column(name = "lohnsteuer_withheld", nullable = false, precision = 12, scale = 2)
	private BigDecimal lohnsteuerWithheld = BigDecimal.ZERO;

	@Column(name = "soli_withheld", nullable = false, precision = 12, scale = 2)
	private BigDecimal soliWithheld = BigDecimal.ZERO;

	@Column(name = "kist_withheld", nullable = false, precision = 12, scale = 2)
	private BigDecimal kistWithheld = BigDecimal.ZERO;

	@Column(name = "kap_tax_withheld", nullable = false, precision = 12, scale = 2)
	private BigDecimal kapTaxWithheld = BigDecimal.ZERO;

	@Column(name = "commuting_days", nullable = false)
	private int commutingDays = 0;

	@Column(name = "commuting_km_one_way", nullable = false)
	private int commutingKmOneWay = 0;

	@Column(name = "homeoffice_days", nullable = false)
	private int homeofficeDays = 0;

	@Column(name = "pension_taxable_pct", nullable = false, precision = 5, scale = 2)
	private BigDecimal pensionTaxablePct = new BigDecimal("84.00");

	@Column(name = "private_pension_ertragsanteil_pct", nullable = false, precision = 5, scale = 2)
	private BigDecimal privatePensionErtragsanteilPct = new BigDecimal("18.00");

	@Column(name = "riester_zulage_received", nullable = false, precision = 10, scale = 2)
	private BigDecimal riesterZulageReceived = BigDecimal.ZERO;

	@Column(name = "unterhalt_recipient_own_income", nullable = false, precision = 12, scale = 2)
	private BigDecimal unterhaltRecipientOwnIncome = BigDecimal.ZERO;

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	public TaxDeclaration() {
	}

	public static TaxDeclaration defaultForYear(int year) {
		TaxDeclaration td = new TaxDeclaration();
		td.setTaxYear(year);
		return td;
	}

	public Integer getTaxYear() { return taxYear; }
	public void setTaxYear(Integer taxYear) { this.taxYear = taxYear; }

	public TaxFilingStatus getFilingStatus() { return filingStatus; }
	public void setFilingStatus(TaxFilingStatus filingStatus) { this.filingStatus = filingStatus; }

	public String getFederalState() { return federalState; }
	public void setFederalState(String federalState) { this.federalState = federalState; }

	public boolean isChurchTax() { return churchTax; }
	public void setChurchTax(boolean churchTax) { this.churchTax = churchTax; }

	public short getChildrenCount() { return childrenCount; }
	public void setChildrenCount(short childrenCount) { this.childrenCount = childrenCount; }

	public BigDecimal getKindergeldReceived() { return kindergeldReceived; }
	public void setKindergeldReceived(BigDecimal kindergeldReceived) { this.kindergeldReceived = kindergeldReceived; }

	public BigDecimal getLohnsteuerWithheld() { return lohnsteuerWithheld; }
	public void setLohnsteuerWithheld(BigDecimal lohnsteuerWithheld) { this.lohnsteuerWithheld = lohnsteuerWithheld; }

	public BigDecimal getSoliWithheld() { return soliWithheld; }
	public void setSoliWithheld(BigDecimal soliWithheld) { this.soliWithheld = soliWithheld; }

	public BigDecimal getKistWithheld() { return kistWithheld; }
	public void setKistWithheld(BigDecimal kistWithheld) { this.kistWithheld = kistWithheld; }

	public BigDecimal getKapTaxWithheld() { return kapTaxWithheld; }
	public void setKapTaxWithheld(BigDecimal kapTaxWithheld) { this.kapTaxWithheld = kapTaxWithheld; }

	public int getCommutingDays() { return commutingDays; }
	public void setCommutingDays(int commutingDays) { this.commutingDays = commutingDays; }

	public int getCommutingKmOneWay() { return commutingKmOneWay; }
	public void setCommutingKmOneWay(int commutingKmOneWay) { this.commutingKmOneWay = commutingKmOneWay; }

	public int getHomeofficeDays() { return homeofficeDays; }
	public void setHomeofficeDays(int homeofficeDays) { this.homeofficeDays = homeofficeDays; }

	public BigDecimal getPensionTaxablePct() { return pensionTaxablePct; }
	public void setPensionTaxablePct(BigDecimal pensionTaxablePct) { this.pensionTaxablePct = pensionTaxablePct; }

	public BigDecimal getPrivatePensionErtragsanteilPct() { return privatePensionErtragsanteilPct; }
	public void setPrivatePensionErtragsanteilPct(BigDecimal privatePensionErtragsanteilPct) { this.privatePensionErtragsanteilPct = privatePensionErtragsanteilPct; }

	public BigDecimal getRiesterZulageReceived() { return riesterZulageReceived; }
	public void setRiesterZulageReceived(BigDecimal riesterZulageReceived) { this.riesterZulageReceived = riesterZulageReceived; }

	public BigDecimal getUnterhaltRecipientOwnIncome() { return unterhaltRecipientOwnIncome; }
	public void setUnterhaltRecipientOwnIncome(BigDecimal unterhaltRecipientOwnIncome) { this.unterhaltRecipientOwnIncome = unterhaltRecipientOwnIncome; }

	public @Nullable String getNotes() { return notes; }
	public void setNotes(@Nullable String notes) { this.notes = notes; }
}
