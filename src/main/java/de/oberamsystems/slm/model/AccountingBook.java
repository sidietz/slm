package de.oberamsystems.slm.model;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;
import org.jspecify.annotations.Nullable;

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "accounting_book")
public class AccountingBook {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private @Nullable UUID id;

	@Column(name = "fiscal_year", nullable = false, unique = true)
	private int fiscalYear;

	@Column(name = "name", nullable = false, columnDefinition = "TEXT")
	private String name = "";

	@Column(name = "closed", nullable = false)
	private boolean closed = false;

	@Column(name = "closed_at", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime closedAt;

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	@Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	public AccountingBook() {
	}

	public AccountingBook(int fiscalYear) {
		this.fiscalYear = fiscalYear;
		this.name = String.valueOf(fiscalYear);
	}

	@PrePersist
	public void prePersist() {
		if (createdAt == null) {
			createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		}
		if (name == null || name.isBlank()) {
			name = String.valueOf(fiscalYear);
		}
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public int getFiscalYear() {
		return fiscalYear;
	}

	public void setFiscalYear(int fiscalYear) {
		this.fiscalYear = fiscalYear;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public boolean isClosed() {
		return closed;
	}

	public void setClosed(boolean closed) {
		this.closed = closed;
	}

	public @Nullable OffsetDateTime getClosedAt() {
		return closedAt;
	}

	public void setClosedAt(@Nullable OffsetDateTime closedAt) {
		this.closedAt = closedAt;
	}

	public @Nullable String getNotes() {
		return notes;
	}

	public void setNotes(@Nullable String notes) {
		this.notes = notes;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(OffsetDateTime createdAt) {
		this.createdAt = createdAt;
	}
}
