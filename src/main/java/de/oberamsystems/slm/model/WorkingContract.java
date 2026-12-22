package de.oberamsystems.slm.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.jspecify.annotations.Nullable;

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
	private LocalDate startDate = LocalDate.now();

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
	@Column(name = "health_insurance_type", nullable = false, columnDefinition = "health_insurance_type")
	private HealthInsuranceType healthInsuranceType = HealthInsuranceType.GKV;

	@Column(name = "gkv_zusatzbeitrag_pct", precision = 5, scale = 2)
	private @Nullable BigDecimal gkvZusatzbeitragPct = new BigDecimal("2.50");

	@Column(name = "pkv_monthly_employee", precision = 10, scale = 2)
	private @Nullable BigDecimal pkvMonthlyEmployee;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "care_insurance_type", nullable = false, columnDefinition = "care_insurance_type")
	private CareInsuranceType careInsuranceType = CareInsuranceType.GPV;

	@Column(name = "ppv_monthly_employee", precision = 10, scale = 2)
	private @Nullable BigDecimal ppvMonthlyEmployee;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "pension_insurance_type", nullable = false, columnDefinition = "pension_insurance_type")
	private PensionInsuranceType pensionInsuranceType = PensionInsuranceType.GRV;

	@Column(name = "self_paid_student_kv_pv_monthly", precision = 10, scale = 2)
	private @Nullable BigDecimal selfPaidStudentKvPvMonthly;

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

	public HealthInsuranceType getHealthInsuranceType() { return healthInsuranceType; }
	public void setHealthInsuranceType(HealthInsuranceType healthInsuranceType) { this.healthInsuranceType = healthInsuranceType; }

	public @Nullable BigDecimal getGkvZusatzbeitragPct() { return gkvZusatzbeitragPct; }
	public void setGkvZusatzbeitragPct(@Nullable BigDecimal gkvZusatzbeitragPct) { this.gkvZusatzbeitragPct = gkvZusatzbeitragPct; }

	public @Nullable BigDecimal getPkvMonthlyEmployee() { return pkvMonthlyEmployee; }
	public void setPkvMonthlyEmployee(@Nullable BigDecimal pkvMonthlyEmployee) { this.pkvMonthlyEmployee = pkvMonthlyEmployee; }

	public CareInsuranceType getCareInsuranceType() { return careInsuranceType; }
	public void setCareInsuranceType(CareInsuranceType careInsuranceType) { this.careInsuranceType = careInsuranceType; }

	public @Nullable BigDecimal getPpvMonthlyEmployee() { return ppvMonthlyEmployee; }
	public void setPpvMonthlyEmployee(@Nullable BigDecimal ppvMonthlyEmployee) { this.ppvMonthlyEmployee = ppvMonthlyEmployee; }

	public PensionInsuranceType getPensionInsuranceType() { return pensionInsuranceType; }
	public void setPensionInsuranceType(PensionInsuranceType pensionInsuranceType) { this.pensionInsuranceType = pensionInsuranceType; }

	public @Nullable BigDecimal getSelfPaidStudentKvPvMonthly() { return selfPaidStudentKvPvMonthly; }
	public void setSelfPaidStudentKvPvMonthly(@Nullable BigDecimal selfPaidStudentKvPvMonthly) { this.selfPaidStudentKvPvMonthly = selfPaidStudentKvPvMonthly; }

	public @Nullable BigDecimal getWeeklyHours() { return weeklyHours; }
	public void setWeeklyHours(@Nullable BigDecimal weeklyHours) { this.weeklyHours = weeklyHours; }

	public @Nullable String getNotes() { return notes; }
	public void setNotes(@Nullable String notes) { this.notes = notes; }
}
