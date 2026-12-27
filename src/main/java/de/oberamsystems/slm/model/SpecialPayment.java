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
@Table(name = "special_payment")
public class SpecialPayment {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@ManyToOne
	@JoinColumn(name = "working_contract_id", referencedColumnName = "id", nullable = false)
	private @Nullable WorkingContract workingContract;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "payment_type", nullable = false, columnDefinition = "special_payment_type")
	private SpecialPaymentType paymentType = SpecialPaymentType.BONUS;

	@Column(name = "payment_date", nullable = false)
	private LocalDate paymentDate = LocalDate.now(TimeZoneConfig.getZoneId());

	@Column(name = "gross_amount", nullable = false, precision = 12, scale = 2)
	private BigDecimal grossAmount = BigDecimal.ZERO;

	@Column(name = "overtime_hours", precision = 6, scale = 2)
	private @Nullable BigDecimal overtimeHours;

	@Column(name = "einmalbezug", nullable = false)
	private boolean einmalbezug = true;

	@Column(name = "description", columnDefinition = "TEXT")
	private @Nullable String description;

	public SpecialPayment() {
	}

	public @Nullable UUID getId() { return id; }
	public void setId(@Nullable UUID id) { this.id = id; }

	public @Nullable WorkingContract getWorkingContract() { return workingContract; }
	public void setWorkingContract(@Nullable WorkingContract workingContract) { this.workingContract = workingContract; }

	public SpecialPaymentType getPaymentType() { return paymentType; }
	public void setPaymentType(SpecialPaymentType paymentType) { this.paymentType = paymentType; }

	public LocalDate getPaymentDate() { return paymentDate; }
	public void setPaymentDate(LocalDate paymentDate) { this.paymentDate = paymentDate; }

	public BigDecimal getGrossAmount() { return grossAmount; }
	public void setGrossAmount(BigDecimal grossAmount) { this.grossAmount = grossAmount; }

	public @Nullable BigDecimal getOvertimeHours() { return overtimeHours; }
	public void setOvertimeHours(@Nullable BigDecimal overtimeHours) { this.overtimeHours = overtimeHours; }

	public boolean isEinmalbezug() { return einmalbezug; }
	public void setEinmalbezug(boolean einmalbezug) { this.einmalbezug = einmalbezug; }

	public @Nullable String getDescription() { return description; }
	public void setDescription(@Nullable String description) { this.description = description; }
}
