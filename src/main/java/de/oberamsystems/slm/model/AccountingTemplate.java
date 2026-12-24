package de.oberamsystems.slm.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;
import org.jspecify.annotations.Nullable;

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

@Entity
@Table(name = "accounting_template")
public class AccountingTemplate {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private @Nullable UUID id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "book_id", nullable = false)
	private AccountingBook book;

	@Column(name = "name", nullable = false, columnDefinition = "TEXT")
	private String name = "";

	@Column(name = "default_description", nullable = false, columnDefinition = "TEXT")
	private String defaultDescription = "";

	@Column(name = "notes", columnDefinition = "TEXT")
	private @Nullable String notes;

	@Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	@OneToMany(mappedBy = "template", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("lineOrder ASC")
	private List<AccountingTemplateLine> lines = new ArrayList<>();

	public AccountingTemplate() {
	}

	@PrePersist
	public void prePersist() {
		if (createdAt == null) {
			createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		}
	}

	public void addLine(AccountingTemplateLine line) {
		line.setTemplate(this);
		line.setLineOrder(lines.size());
		lines.add(line);
	}

	public boolean isPercentageBased() {
		return lines.stream().anyMatch(l -> l.getPercentage() != null);
	}

	@Transient
	public @Nullable BigDecimal getFixedTotalAmount() {
		if (lines.isEmpty() || isPercentageBased()) {
			return null;
		}
		BigDecimal total = BigDecimal.ZERO;
		for (AccountingTemplateLine line : lines) {
			BigDecimal fixed = line.getFixedAmount();
			if (fixed != null && fixed.compareTo(BigDecimal.ZERO) > 0) {
				total = total.add(fixed);
			}
		}
		return total.compareTo(BigDecimal.ZERO) > 0 ? total.setScale(2, RoundingMode.HALF_UP) : null;
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public AccountingBook getBook() {
		return book;
	}

	public void setBook(AccountingBook book) {
		this.book = book;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getDefaultDescription() {
		return defaultDescription;
	}

	public void setDefaultDescription(String defaultDescription) {
		this.defaultDescription = defaultDescription;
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

	public List<AccountingTemplateLine> getLines() {
		return lines;
	}

	public void setLines(List<AccountingTemplateLine> lines) {
		this.lines = lines;
	}
}
