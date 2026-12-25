package de.oberamsystems.slm.model;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;
import org.jspecify.annotations.Nullable;

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "accounting_bank_import_rule")
public class AccountingBankImportRule {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private @Nullable UUID id;

	@Column(name = "name", nullable = false, columnDefinition = "TEXT")
	private String name = "";

	@Column(name = "pattern", nullable = false, columnDefinition = "TEXT")
	private String pattern = "";

	@Column(name = "match_type", nullable = false, columnDefinition = "TEXT")
	private String matchType = "CONTAINS";

	@Column(name = "direction", nullable = false, columnDefinition = "TEXT")
	private String direction = "ANY";

	@Column(name = "target_account_full_name", nullable = false, columnDefinition = "TEXT")
	private String targetAccountFullName = "";

	@Column(name = "priority", nullable = false)
	private int priority = 100;

	@Column(name = "active", nullable = false)
	private boolean active = true;

	@Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	public AccountingBankImportRule() {
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getPattern() {
		return pattern;
	}

	public void setPattern(String pattern) {
		this.pattern = pattern;
	}

	public String getMatchType() {
		return matchType;
	}

	public void setMatchType(String matchType) {
		this.matchType = matchType;
	}

	public String getDirection() {
		return direction;
	}

	public void setDirection(String direction) {
		this.direction = direction;
	}

	public String getTargetAccountFullName() {
		return targetAccountFullName;
	}

	public void setTargetAccountFullName(String targetAccountFullName) {
		this.targetAccountFullName = targetAccountFullName;
	}

	public int getPriority() {
		return priority;
	}

	public void setPriority(int priority) {
		this.priority = priority;
	}

	public boolean isActive() {
		return active;
	}

	public void setActive(boolean active) {
		this.active = active;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(OffsetDateTime createdAt) {
		this.createdAt = createdAt;
	}
}
