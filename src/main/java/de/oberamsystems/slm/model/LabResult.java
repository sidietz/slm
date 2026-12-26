package de.oberamsystems.slm.model;

import java.math.BigDecimal;
import java.time.LocalDate;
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
@Table(name = "lab_result")
public class LabResult {

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "lab_report_id", nullable = false)
	private @Nullable LabReport labReport;

	@Column(name = "sample_date", nullable = false)
	private LocalDate sampleDate = LocalDate.now(TimeZoneConfig.getZoneId());

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "category", nullable = false)
	private LabResultCategory category = LabResultCategory.BLOOD_PANEL;

	@Column(name = "analyte_name", nullable = false, columnDefinition = "TEXT")
	private String analyteName = "";

	@Column(name = "analyte_key", nullable = false, columnDefinition = "TEXT")
	private String analyteKey = "";

	@Column(name = "numeric_value", precision = 14, scale = 4)
	private @Nullable BigDecimal numericValue;

	@Column(name = "value_text", columnDefinition = "TEXT")
	private @Nullable String valueText;

	@Column(name = "unit", columnDefinition = "TEXT")
	private @Nullable String unit;

	@Column(name = "reference_min", precision = 14, scale = 4)
	private @Nullable BigDecimal referenceMin;

	@Column(name = "reference_max", precision = 14, scale = 4)
	private @Nullable BigDecimal referenceMax;

	@Column(name = "reference_text", columnDefinition = "TEXT")
	private @Nullable String referenceText;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "flag", nullable = false)
	private LabResultFlag flag = LabResultFlag.UNKNOWN;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "medication_id")
	private @Nullable Medication medication;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "dose_timing", nullable = false)
	private DrugLevelTiming doseTiming = DrugLevelTiming.NOT_APPLICABLE;

	@Column(name = "hours_since_last_dose", precision = 6, scale = 2)
	private @Nullable BigDecimal hoursSinceLastDose;

	@Column(name = "confirmed", nullable = false)
	private boolean confirmed = true;

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	public LabResult() {
	}

	@PrePersist
	public void prePersist() {
		if (this.sampleDate == null) {
			this.sampleDate = LocalDate.now(TimeZoneConfig.getZoneId());
		}
		if (this.category == null) {
			this.category = LabResultCategory.BLOOD_PANEL;
		}
		if (this.flag == null) {
			this.flag = LabResultFlag.UNKNOWN;
		}
		if (this.doseTiming == null) {
			this.doseTiming = DrugLevelTiming.NOT_APPLICABLE;
		}
	}

	public String getFormattedValue() {
		if (valueText != null && !valueText.isBlank()) {
			return valueText + (unit != null && !unit.isBlank() ? " " + unit : "");
		}
		if (numericValue != null) {
			String s = numericValue.stripTrailingZeros().toPlainString();
			return s + (unit != null && !unit.isBlank() ? " " + unit : "");
		}
		return "—";
	}

	public @Nullable UUID getId() { return id; }
	public void setId(@Nullable UUID id) { this.id = id; }
	public @Nullable LabReport getLabReport() { return labReport; }
	public void setLabReport(@Nullable LabReport labReport) { this.labReport = labReport; }
	public LocalDate getSampleDate() { return sampleDate; }
	public void setSampleDate(LocalDate sampleDate) { this.sampleDate = sampleDate; }
	public LabResultCategory getCategory() { return category; }
	public void setCategory(LabResultCategory category) { this.category = category != null ? category : LabResultCategory.BLOOD_PANEL; }
	public String getAnalyteName() { return analyteName; }
	public void setAnalyteName(String analyteName) { this.analyteName = analyteName; }
	public String getAnalyteKey() { return analyteKey; }
	public void setAnalyteKey(String analyteKey) { this.analyteKey = analyteKey; }
	public @Nullable BigDecimal getNumericValue() { return numericValue; }
	public void setNumericValue(@Nullable BigDecimal numericValue) { this.numericValue = numericValue; }
	public @Nullable String getValueText() { return valueText; }
	public void setValueText(@Nullable String valueText) { this.valueText = valueText; }
	public @Nullable String getUnit() { return unit; }
	public void setUnit(@Nullable String unit) { this.unit = unit; }
	public @Nullable BigDecimal getReferenceMin() { return referenceMin; }
	public void setReferenceMin(@Nullable BigDecimal referenceMin) { this.referenceMin = referenceMin; }
	public @Nullable BigDecimal getReferenceMax() { return referenceMax; }
	public void setReferenceMax(@Nullable BigDecimal referenceMax) { this.referenceMax = referenceMax; }
	public @Nullable String getReferenceText() { return referenceText; }
	public void setReferenceText(@Nullable String referenceText) { this.referenceText = referenceText; }
	public LabResultFlag getFlag() { return flag; }
	public void setFlag(LabResultFlag flag) { this.flag = flag != null ? flag : LabResultFlag.UNKNOWN; }
	public @Nullable Medication getMedication() { return medication; }
	public void setMedication(@Nullable Medication medication) { this.medication = medication; }
	public DrugLevelTiming getDoseTiming() { return doseTiming; }
	public void setDoseTiming(DrugLevelTiming doseTiming) { this.doseTiming = doseTiming != null ? doseTiming : DrugLevelTiming.NOT_APPLICABLE; }
	public @Nullable BigDecimal getHoursSinceLastDose() { return hoursSinceLastDose; }
	public void setHoursSinceLastDose(@Nullable BigDecimal hoursSinceLastDose) { this.hoursSinceLastDose = hoursSinceLastDose; }
	public boolean isConfirmed() { return confirmed; }
	public void setConfirmed(boolean confirmed) { this.confirmed = confirmed; }
	public @Nullable String getNotes() { return notes; }
	public void setNotes(@Nullable String notes) { this.notes = notes; }
}
