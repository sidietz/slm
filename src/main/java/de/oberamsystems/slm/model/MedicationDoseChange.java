package de.oberamsystems.slm.model;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;
import org.hibernate.annotations.UuidGenerator.Style;
import org.jspecify.annotations.Nullable;

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "medication_dose_change")
public class MedicationDoseChange {

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "medication_id", nullable = false)
	private @Nullable Medication medication;

	@Column(name = "effective_date", nullable = false)
	private LocalDate effectiveDate = LocalDate.now(TimeZoneConfig.getZoneId());

	@Column(name = "previous_dosage", columnDefinition = "TEXT")
	private @Nullable String previousDosage;

	@Column(name = "new_dosage", nullable = false, columnDefinition = "TEXT")
	private String newDosage = "";

	@Column(name = "reason", columnDefinition = "TEXT")
	private @Nullable String reason;

	@Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	public MedicationDoseChange() {
	}

	@PrePersist
	public void prePersist() {
		if (this.createdAt == null) {
			this.createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		}
		if (this.effectiveDate == null) {
			this.effectiveDate = LocalDate.now(TimeZoneConfig.getZoneId());
		}
	}

	public @Nullable UUID getId() { return id; }
	public void setId(@Nullable UUID id) { this.id = id; }
	public @Nullable Medication getMedication() { return medication; }
	public void setMedication(@Nullable Medication medication) { this.medication = medication; }
	public LocalDate getEffectiveDate() { return effectiveDate; }
	public void setEffectiveDate(LocalDate effectiveDate) { this.effectiveDate = effectiveDate; }
	public @Nullable String getPreviousDosage() { return previousDosage; }
	public void setPreviousDosage(@Nullable String previousDosage) { this.previousDosage = previousDosage; }
	public String getNewDosage() { return newDosage; }
	public void setNewDosage(String newDosage) { this.newDosage = newDosage; }
	public @Nullable String getReason() { return reason; }
	public void setReason(@Nullable String reason) { this.reason = reason; }
	public OffsetDateTime getCreatedAt() { return createdAt; }
	public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
