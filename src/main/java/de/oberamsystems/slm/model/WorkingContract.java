package de.oberamsystems.slm.model;

import java.math.BigDecimal;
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
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "working_contract")
public class WorkingContract {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@ManyToOne
	@JoinColumn(name = "employer_id", referencedColumnName = "id", nullable = false)
	private @Nullable Employer employer;

	@Column(name = "title", nullable = false, columnDefinition = "TEXT")
	private String title = "";

	@Column(name = "start_date", nullable = false)
	private LocalDate startDate = LocalDate.now(TimeZoneConfig.getZoneId());

	@Column(name = "end_date")
	private @Nullable LocalDate endDate;

	@Column(name = "active", nullable = false)
	private boolean active = true;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "employment_type", nullable = false, columnDefinition = "employment_type")
	private EmploymentType employmentType = EmploymentType.REGULAR;

	@Column(name = "tax_class", nullable = false)
	private short taxClass = 1;

	@Column(name = "minijob_pauschalsteuer", nullable = false)
	private boolean minijobPauschalsteuer = false;

	@Column(name = "church_tax", nullable = false)
	private boolean churchTax = false;

	@Column(name = "federal_state", nullable = false, columnDefinition = "TEXT")
	private String federalState = "BY";

	@Column(name = "children_count", nullable = false)
	private short childrenCount = 0;

	@Column(name = "childless_over_23", nullable = false)
	private boolean childlessOver23 = false;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "pension_insurance_type", nullable = false, columnDefinition = "pension_insurance_type")
	private PensionInsuranceType pensionInsuranceType = PensionInsuranceType.GRV;

	@Column(name = "weekly_hours", precision = 5, scale = 2)
	private @Nullable BigDecimal weeklyHours;

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	public WorkingContract() {
	}

	public @Nullable UUID getId() { return id; }
	public void setId(@Nullable UUID id) { this.id = id; }

	public @Nullable Employer getEmployer() { return employer; }
	public void setEmployer(@Nullable Employer employer) { this.employer = employer; }

	public String getTitle() { return title; }
	public void setTitle(String title) { this.title = title; }

	public LocalDate getStartDate() { return startDate; }
	public void setStartDate(LocalDate startDate) { this.startDate = startDate; }

	public @Nullable LocalDate getEndDate() { return endDate; }
	public void setEndDate(@Nullable LocalDate endDate) { this.endDate = endDate; }

	public boolean isActive() { return active; }
	public void setActive(boolean active) { this.active = active; }

	public EmploymentType getEmploymentType() { return employmentType; }
	public void setEmploymentType(EmploymentType employmentType) { this.employmentType = employmentType; }

	public short getTaxClass() { return taxClass; }
	public void setTaxClass(short taxClass) { this.taxClass = taxClass; }

	public boolean isMinijobPauschalsteuer() { return minijobPauschalsteuer; }
	public void setMinijobPauschalsteuer(boolean minijobPauschalsteuer) { this.minijobPauschalsteuer = minijobPauschalsteuer; }

	public boolean isChurchTax() { return churchTax; }
	public void setChurchTax(boolean churchTax) { this.churchTax = churchTax; }

	public String getFederalState() { return federalState; }
	public void setFederalState(String federalState) { this.federalState = federalState; }

	public short getChildrenCount() { return childrenCount; }
	public void setChildrenCount(short childrenCount) { this.childrenCount = childrenCount; }

	public boolean isChildlessOver23() { return childlessOver23; }
	public void setChildlessOver23(boolean childlessOver23) { this.childlessOver23 = childlessOver23; }

	public PensionInsuranceType getPensionInsuranceType() { return pensionInsuranceType; }
	public void setPensionInsuranceType(PensionInsuranceType pensionInsuranceType) { this.pensionInsuranceType = pensionInsuranceType; }

	public @Nullable BigDecimal getWeeklyHours() { return weeklyHours; }
	public void setWeeklyHours(@Nullable BigDecimal weeklyHours) { this.weeklyHours = weeklyHours; }

	public @Nullable String getNotes() { return notes; }
	public void setNotes(@Nullable String notes) { this.notes = notes; }
}
