package de.oberamsystems.slm.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "accounting_scheduled_tx")
public class AccountingScheduledTx {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private @Nullable UUID id;

	@Column(name = "name", nullable = false, columnDefinition = "TEXT")
	private String name = "";

	@ManyToOne(fetch = FetchType.EAGER)
	@JoinColumn(name = "template_id", nullable = false)
	private AccountingTemplate template;

	@Column(name = "amount", precision = 14, scale = 2)
	private @Nullable BigDecimal amount;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "frequency", nullable = false, columnDefinition = "schedule_frequency")
	private ScheduleFrequency frequency = ScheduleFrequency.MONTHLY;

	@Column(name = "next_run_date", nullable = false, columnDefinition = "DATE")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private LocalDate nextRunDate = LocalDate.now(TimeZoneConfig.getZoneId());

	@Column(name = "end_date", columnDefinition = "DATE")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate endDate;

	@Column(name = "last_run_date", columnDefinition = "DATE")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate lastRunDate;

	@Column(name = "active", nullable = false)
	private boolean active = true;

	@Column(name = "auto_post", nullable = false)
	private boolean autoPost = false;

	public AccountingScheduledTx() {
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

	public AccountingTemplate getTemplate() {
		return template;
	}

	public void setTemplate(AccountingTemplate template) {
		this.template = template;
	}

	public @Nullable BigDecimal getAmount() {
		return amount;
	}

	public void setAmount(@Nullable BigDecimal amount) {
		this.amount = amount;
	}

	public ScheduleFrequency getFrequency() {
		return frequency;
	}

	public void setFrequency(ScheduleFrequency frequency) {
		this.frequency = frequency;
	}

	public LocalDate getNextRunDate() {
		return nextRunDate;
	}

	public void setNextRunDate(LocalDate nextRunDate) {
		this.nextRunDate = nextRunDate;
	}

	public @Nullable LocalDate getEndDate() {
		return endDate;
	}

	public void setEndDate(@Nullable LocalDate endDate) {
		this.endDate = endDate;
	}

	public @Nullable LocalDate getLastRunDate() {
		return lastRunDate;
	}

	public void setLastRunDate(@Nullable LocalDate lastRunDate) {
		this.lastRunDate = lastRunDate;
	}

	public boolean isActive() {
		return active;
	}

	public void setActive(boolean active) {
		this.active = active;
	}

	public boolean isAutoPost() {
		return autoPost;
	}

	public void setAutoPost(boolean autoPost) {
		this.autoPost = autoPost;
	}
}
