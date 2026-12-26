package de.oberamsystems.slm.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;
import org.hibernate.annotations.UuidGenerator.Style;
import org.jspecify.annotations.Nullable;

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "health_biometric")
public class HealthBiometric {

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@Column(name = "measured_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime measuredAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	@Column(name = "weight_kg", precision = 6, scale = 2)
	private @Nullable BigDecimal weightKg;

	@Column(name = "body_fat_pct", precision = 5, scale = 2)
	private @Nullable BigDecimal bodyFatPct;

	@Column(name = "systolic_bp")
	private @Nullable Integer systolicBp;

	@Column(name = "diastolic_bp")
	private @Nullable Integer diastolicBp;

	@Column(name = "resting_hr")
	private @Nullable Integer restingHr;

	@Column(name = "blood_glucose_mg_dl", precision = 6, scale = 1)
	private @Nullable BigDecimal bloodGlucoseMgDl;

	@Column(name = "body_temp_c", precision = 4, scale = 1)
	private @Nullable BigDecimal bodyTempC;

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	public HealthBiometric() {
	}

	@PrePersist
	public void prePersist() {
		if (this.measuredAt == null) {
			this.measuredAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		}
	}

	public @Nullable UUID getId() { return id; }
	public void setId(@Nullable UUID id) { this.id = id; }
	public OffsetDateTime getMeasuredAt() { return measuredAt; }
	public void setMeasuredAt(OffsetDateTime measuredAt) { this.measuredAt = measuredAt; }
	public @Nullable BigDecimal getWeightKg() { return weightKg; }
	public void setWeightKg(@Nullable BigDecimal weightKg) { this.weightKg = weightKg; }
	public @Nullable BigDecimal getBodyFatPct() { return bodyFatPct; }
	public void setBodyFatPct(@Nullable BigDecimal bodyFatPct) { this.bodyFatPct = bodyFatPct; }
	public @Nullable Integer getSystolicBp() { return systolicBp; }
	public void setSystolicBp(@Nullable Integer systolicBp) { this.systolicBp = systolicBp; }
	public @Nullable Integer getDiastolicBp() { return diastolicBp; }
	public void setDiastolicBp(@Nullable Integer diastolicBp) { this.diastolicBp = diastolicBp; }
	public @Nullable Integer getRestingHr() { return restingHr; }
	public void setRestingHr(@Nullable Integer restingHr) { this.restingHr = restingHr; }
	public @Nullable BigDecimal getBloodGlucoseMgDl() { return bloodGlucoseMgDl; }
	public void setBloodGlucoseMgDl(@Nullable BigDecimal bloodGlucoseMgDl) { this.bloodGlucoseMgDl = bloodGlucoseMgDl; }
	public @Nullable BigDecimal getBodyTempC() { return bodyTempC; }
	public void setBodyTempC(@Nullable BigDecimal bodyTempC) { this.bodyTempC = bodyTempC; }
	public @Nullable String getNotes() { return notes; }
	public void setNotes(@Nullable String notes) { this.notes = notes; }
}
