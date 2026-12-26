package de.oberamsystems.slm.model;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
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
@Table(name = "vaccination")
public class Vaccination {

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@Column(name = "vaccine_name", nullable = false, columnDefinition = "TEXT")
	private String vaccineName = "";

	@Column(name = "disease_target", columnDefinition = "TEXT")
	private @Nullable String diseaseTarget;

	@Column(name = "dose_number")
	private @Nullable Integer doseNumber;

	@Column(name = "administered_date", nullable = false)
	private LocalDate administeredDate = LocalDate.now(TimeZoneConfig.getZoneId());

	@Column(name = "next_booster_date")
	private @Nullable LocalDate nextBoosterDate;

	@Column(name = "batch_number", columnDefinition = "TEXT")
	private @Nullable String batchNumber;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "doctor_id")
	private @Nullable Doctor doctor;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "vault_document_id")
	private @Nullable VaultDocument vaultDocument;

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	public Vaccination() {
	}

	@PrePersist
	public void prePersist() {
		if (this.administeredDate == null) {
			this.administeredDate = LocalDate.now(TimeZoneConfig.getZoneId());
		}
	}

	public @Nullable Long getDaysUntilBooster() {
		if (nextBoosterDate == null) {
			return null;
		}
		return ChronoUnit.DAYS.between(LocalDate.now(TimeZoneConfig.getZoneId()), nextBoosterDate);
	}

	public boolean isBoosterOverdue() {
		Long d = getDaysUntilBooster();
		return d != null && d < 0;
	}

	public boolean isBoosterDueSoon() {
		Long d = getDaysUntilBooster();
		return d != null && d >= 0 && d <= 30;
	}

	public @Nullable UUID getId() { return id; }
	public void setId(@Nullable UUID id) { this.id = id; }
	public String getVaccineName() { return vaccineName; }
	public void setVaccineName(String vaccineName) { this.vaccineName = vaccineName; }
	public @Nullable String getDiseaseTarget() { return diseaseTarget; }
	public void setDiseaseTarget(@Nullable String diseaseTarget) { this.diseaseTarget = diseaseTarget; }
	public @Nullable Integer getDoseNumber() { return doseNumber; }
	public void setDoseNumber(@Nullable Integer doseNumber) { this.doseNumber = doseNumber; }
	public LocalDate getAdministeredDate() { return administeredDate; }
	public void setAdministeredDate(LocalDate administeredDate) { this.administeredDate = administeredDate; }
	public @Nullable LocalDate getNextBoosterDate() { return nextBoosterDate; }
	public void setNextBoosterDate(@Nullable LocalDate nextBoosterDate) { this.nextBoosterDate = nextBoosterDate; }
	public @Nullable String getBatchNumber() { return batchNumber; }
	public void setBatchNumber(@Nullable String batchNumber) { this.batchNumber = batchNumber; }
	public @Nullable Doctor getDoctor() { return doctor; }
	public void setDoctor(@Nullable Doctor doctor) { this.doctor = doctor; }
	public @Nullable VaultDocument getVaultDocument() { return vaultDocument; }
	public void setVaultDocument(@Nullable VaultDocument vaultDocument) { this.vaultDocument = vaultDocument; }
	public @Nullable String getNotes() { return notes; }
	public void setNotes(@Nullable String notes) { this.notes = notes; }
}
