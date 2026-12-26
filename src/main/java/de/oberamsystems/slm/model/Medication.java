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

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "medication")
public class Medication {

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@Column(name = "name", nullable = false, columnDefinition = "TEXT")
	private String name = "";

	@Column(name = "active_ingredient", columnDefinition = "TEXT")
	private @Nullable String activeIngredient;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "category", nullable = false)
	private MedicationCategory category = MedicationCategory.PRESCRIPTION;

	@Column(name = "dosage", nullable = false, columnDefinition = "TEXT")
	private String dosage = "";

	@Column(name = "frequency", columnDefinition = "TEXT")
	private @Nullable String frequency;

	@Column(name = "start_date", nullable = false)
	private LocalDate startDate = LocalDate.now(TimeZoneConfig.getZoneId());

	@Column(name = "end_date")
	private @Nullable LocalDate endDate;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "prescribing_doctor_id")
	private @Nullable Doctor prescribingDoctor;

	@Column(name = "tdm_target_min", precision = 14, scale = 4)
	private @Nullable BigDecimal tdmTargetMin;

	@Column(name = "tdm_target_max", precision = 14, scale = 4)
	private @Nullable BigDecimal tdmTargetMax;

	@Column(name = "tdm_unit", columnDefinition = "TEXT")
	private @Nullable String tdmUnit;

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	@Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	public Medication() {
	}

	@PrePersist
	public void prePersist() {
		if (this.createdAt == null) {
			this.createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		}
		if (this.startDate == null) {
			this.startDate = LocalDate.now(TimeZoneConfig.getZoneId());
		}
		if (this.category == null) {
			this.category = MedicationCategory.PRESCRIPTION;
		}
	}

	public boolean isActive() {
		return endDate == null || !endDate.isBefore(LocalDate.now(TimeZoneConfig.getZoneId()));
	}

	public @Nullable UUID getId() { return id; }
	public void setId(@Nullable UUID id) { this.id = id; }
	public String getName() { return name; }
	public void setName(String name) { this.name = name; }
	public @Nullable String getActiveIngredient() { return activeIngredient; }
	public void setActiveIngredient(@Nullable String activeIngredient) { this.activeIngredient = activeIngredient; }
	public MedicationCategory getCategory() { return category; }
	public void setCategory(MedicationCategory category) { this.category = category != null ? category : MedicationCategory.PRESCRIPTION; }
	public String getDosage() { return dosage; }
	public void setDosage(String dosage) { this.dosage = dosage; }
	public @Nullable String getFrequency() { return frequency; }
	public void setFrequency(@Nullable String frequency) { this.frequency = frequency; }
	public LocalDate getStartDate() { return startDate; }
	public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
	public @Nullable LocalDate getEndDate() { return endDate; }
	public void setEndDate(@Nullable LocalDate endDate) { this.endDate = endDate; }
	public @Nullable Doctor getPrescribingDoctor() { return prescribingDoctor; }
	public void setPrescribingDoctor(@Nullable Doctor prescribingDoctor) { this.prescribingDoctor = prescribingDoctor; }
	public @Nullable BigDecimal getTdmTargetMin() { return tdmTargetMin; }
	public void setTdmTargetMin(@Nullable BigDecimal tdmTargetMin) { this.tdmTargetMin = tdmTargetMin; }
	public @Nullable BigDecimal getTdmTargetMax() { return tdmTargetMax; }
	public void setTdmTargetMax(@Nullable BigDecimal tdmTargetMax) { this.tdmTargetMax = tdmTargetMax; }
	public @Nullable String getTdmUnit() { return tdmUnit; }
	public void setTdmUnit(@Nullable String tdmUnit) { this.tdmUnit = tdmUnit; }
	public @Nullable String getNotes() { return notes; }
	public void setNotes(@Nullable String notes) { this.notes = notes; }
	public OffsetDateTime getCreatedAt() { return createdAt; }
	public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
