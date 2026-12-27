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
@Table(name = "salary_period")
public class SalaryPeriod {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@ManyToOne
	@JoinColumn(name = "working_contract_id", referencedColumnName = "id", nullable = false)
	private @Nullable WorkingContract workingContract;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "pay_type", nullable = false, columnDefinition = "pay_type")
	private PayType payType = PayType.HOURLY;

	@Column(name = "hourly_rate", precision = 10, scale = 2)
	private @Nullable BigDecimal hourlyRate;

	@Column(name = "monthly_gross", precision = 12, scale = 2)
	private @Nullable BigDecimal monthlyGross;

	@Column(name = "valid_from", nullable = false)
	private LocalDate validFrom = LocalDate.now(TimeZoneConfig.getZoneId());

	@Column(name = "valid_to")
	private @Nullable LocalDate validTo;

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	public SalaryPeriod() {
	}

	public boolean isActive() {
		return validTo == null;
	}

	public @Nullable UUID getId() { return id; }
	public void setId(@Nullable UUID id) { this.id = id; }

	public @Nullable WorkingContract getWorkingContract() { return workingContract; }
	public void setWorkingContract(@Nullable WorkingContract workingContract) { this.workingContract = workingContract; }

	public PayType getPayType() { return payType; }
	public void setPayType(PayType payType) { this.payType = payType; }

	public @Nullable BigDecimal getHourlyRate() { return hourlyRate; }
	public void setHourlyRate(@Nullable BigDecimal hourlyRate) { this.hourlyRate = hourlyRate; }

	public @Nullable BigDecimal getMonthlyGross() { return monthlyGross; }
	public void setMonthlyGross(@Nullable BigDecimal monthlyGross) { this.monthlyGross = monthlyGross; }

	public LocalDate getValidFrom() { return validFrom; }
	public void setValidFrom(LocalDate validFrom) { this.validFrom = validFrom; }

	public @Nullable LocalDate getValidTo() { return validTo; }
	public void setValidTo(@Nullable LocalDate validTo) { this.validTo = validTo; }

	public @Nullable String getNotes() { return notes; }
	public void setNotes(@Nullable String notes) { this.notes = notes; }
}
