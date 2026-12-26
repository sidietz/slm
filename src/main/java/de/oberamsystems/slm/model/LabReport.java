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
@Table(name = "lab_report")
public class LabReport {

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@Column(name = "title", nullable = false, columnDefinition = "TEXT")
	private String title = "";

	@Column(name = "report_date", nullable = false)
	private LocalDate reportDate = LocalDate.now(TimeZoneConfig.getZoneId());

	@Column(name = "sample_datetime", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime sampleDatetime;

	@Column(name = "lab_name", columnDefinition = "TEXT")
	private @Nullable String labName;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "doctor_id")
	private @Nullable Doctor doctor;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "appointment_id")
	private @Nullable Appointment appointment;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "vault_document_id")
	private @Nullable VaultDocument vaultDocument;

	@Column(name = "extraction_status", nullable = false, length = 20)
	private String extractionStatus = "MANUAL";

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	@Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	public LabReport() {
	}

	@PrePersist
	public void prePersist() {
		if (this.createdAt == null) {
			this.createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		}
		if (this.reportDate == null) {
			this.reportDate = LocalDate.now(TimeZoneConfig.getZoneId());
		}
		if (this.extractionStatus == null || this.extractionStatus.isBlank()) {
			this.extractionStatus = "MANUAL";
		}
	}

	public @Nullable UUID getId() { return id; }
	public void setId(@Nullable UUID id) { this.id = id; }
	public String getTitle() { return title; }
	public void setTitle(String title) { this.title = title; }
	public LocalDate getReportDate() { return reportDate; }
	public void setReportDate(LocalDate reportDate) { this.reportDate = reportDate; }
	public @Nullable OffsetDateTime getSampleDatetime() { return sampleDatetime; }
	public void setSampleDatetime(@Nullable OffsetDateTime sampleDatetime) { this.sampleDatetime = sampleDatetime; }
	public @Nullable String getLabName() { return labName; }
	public void setLabName(@Nullable String labName) { this.labName = labName; }
	public @Nullable Doctor getDoctor() { return doctor; }
	public void setDoctor(@Nullable Doctor doctor) { this.doctor = doctor; }
	public @Nullable Appointment getAppointment() { return appointment; }
	public void setAppointment(@Nullable Appointment appointment) { this.appointment = appointment; }
	public @Nullable VaultDocument getVaultDocument() { return vaultDocument; }
	public void setVaultDocument(@Nullable VaultDocument vaultDocument) { this.vaultDocument = vaultDocument; }
	public String getExtractionStatus() { return extractionStatus; }
	public void setExtractionStatus(String extractionStatus) { this.extractionStatus = extractionStatus; }
	public @Nullable String getNotes() { return notes; }
	public void setNotes(@Nullable String notes) { this.notes = notes; }
	public OffsetDateTime getCreatedAt() { return createdAt; }
	public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
