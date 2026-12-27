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
import jakarta.persistence.Table;

@Entity
@Table(name = "insurance_period")
public class InsurancePeriod {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@Column(name = "provider_name", nullable = false, columnDefinition = "TEXT")
	private String providerName = "";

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

	@Column(name = "self_paid_student_kv_pv_monthly", precision = 10, scale = 2)
	private @Nullable BigDecimal selfPaidStudentKvPvMonthly;

	@Column(name = "valid_from", nullable = false)
	private LocalDate validFrom = LocalDate.now(TimeZoneConfig.getZoneId());

	@Column(name = "valid_to")
	private @Nullable LocalDate validTo;

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	public InsurancePeriod() {
	}

	public static InsurancePeriod defaultStatutory() {
		InsurancePeriod ip = new InsurancePeriod();
		ip.setProviderName("Default GKV");
		ip.setHealthInsuranceType(HealthInsuranceType.GKV);
		ip.setGkvZusatzbeitragPct(new BigDecimal("2.50"));
		ip.setCareInsuranceType(CareInsuranceType.GPV);
		return ip;
	}

	public boolean isActive() {
		return validTo == null;
	}

	public @Nullable UUID getId() { return id; }
	public void setId(@Nullable UUID id) { this.id = id; }

	public String getProviderName() { return providerName; }
	public void setProviderName(String providerName) { this.providerName = providerName; }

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

	public @Nullable BigDecimal getSelfPaidStudentKvPvMonthly() { return selfPaidStudentKvPvMonthly; }
	public void setSelfPaidStudentKvPvMonthly(@Nullable BigDecimal selfPaidStudentKvPvMonthly) { this.selfPaidStudentKvPvMonthly = selfPaidStudentKvPvMonthly; }

	public LocalDate getValidFrom() { return validFrom; }
	public void setValidFrom(LocalDate validFrom) { this.validFrom = validFrom; }

	public @Nullable LocalDate getValidTo() { return validTo; }
	public void setValidTo(@Nullable LocalDate validTo) { this.validTo = validTo; }

	public @Nullable String getNotes() { return notes; }
	public void setNotes(@Nullable String notes) { this.notes = notes; }
}
