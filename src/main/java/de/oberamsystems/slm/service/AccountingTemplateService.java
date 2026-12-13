package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingTemplate;
import de.oberamsystems.slm.model.AccountingTemplateLine;
import de.oberamsystems.slm.model.AccountingTemplateRepository;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.service.AccountingService.SplitInput;

@Service
public class AccountingTemplateService {

	public record TemplateLineInput(
			UUID accountId,
			@Nullable BigDecimal percentage,
			@Nullable BigDecimal fixedAmount,
			@Nullable String memo) {
	}

	private final AccountingTemplateRepository templateRepo;
	private final AccountingAccountRepository accountRepo;
	private final AccountingService accountingService;

	public AccountingTemplateService(
			AccountingTemplateRepository templateRepo,
			AccountingAccountRepository accountRepo,
			AccountingService accountingService) {
		this.templateRepo = templateRepo;
		this.accountRepo = accountRepo;
		this.accountingService = accountingService;
	}

	public List<AccountingTemplate> listTemplates() {
		return templateRepo.findAllWithLinesOrderByNameAsc();
	}

	@Transactional
	public AccountingTemplate createTemplate(
			String name,
			String defaultDescription,
			@Nullable String notes,
			List<TemplateLineInput> lines) {

		String cleanName = name.trim();
		String cleanDesc = defaultDescription.trim();
		if (cleanName.isEmpty() || cleanDesc.isEmpty()) {
			throw new IllegalArgumentException("Template name and default description are required.");
		}
		if (templateRepo.findByNameIgnoreCaseWithLines(cleanName).isPresent()) {
			throw new IllegalArgumentException("A template named '" + cleanName + "' already exists.");
		}
		if (lines == null || lines.size() < 2) {
			throw new IllegalArgumentException("A template requires at least 2 split lines.");
		}

		boolean hasPercentages = lines.stream().anyMatch(l -> l.percentage() != null);
		boolean hasFixed = lines.stream().anyMatch(l -> l.fixedAmount() != null);
		if (hasPercentages && hasFixed) {
			throw new IllegalArgumentException("Template lines must use either percentages or fixed amounts, not both.");
		}
		if (!hasPercentages && !hasFixed) {
			throw new IllegalArgumentException("Each template line must specify a percentage or a fixed amount.");
		}

		BigDecimal sum = BigDecimal.ZERO;
		AccountingTemplate template = new AccountingTemplate();
		template.setName(cleanName);
		template.setDefaultDescription(cleanDesc);
		template.setNotes(notes != null && !notes.isBlank() ? notes.trim() : null);

		for (TemplateLineInput li : lines) {
			AccountingAccount account = accountRepo.findById(li.accountId())
					.orElseThrow(() -> new IllegalArgumentException("Account not found: " + li.accountId()));
			if (account.isPlaceholder()) {
				throw new IllegalArgumentException("Cannot use placeholder account in template: " + account.getFullName());
			}
			BigDecimal val = hasPercentages ? li.percentage() : li.fixedAmount();
			if (val == null || val.compareTo(BigDecimal.ZERO) == 0) {
				throw new IllegalArgumentException("Every template line must have a non-zero value.");
			}
			sum = sum.add(val);
			template.addLine(new AccountingTemplateLine(
					account,
					li.percentage() != null ? li.percentage().setScale(4, RoundingMode.HALF_UP) : null,
					li.fixedAmount() != null ? li.fixedAmount().setScale(2, RoundingMode.HALF_UP) : null,
					li.memo() != null && !li.memo().isBlank() ? li.memo().trim() : null));
		}

		if (sum.compareTo(BigDecimal.ZERO) != 0) {
			throw new IllegalArgumentException(
					"Template lines must balance to 0 (current sum: " + sum.toPlainString() + ").");
		}

		return templateRepo.save(template);
	}

	@Transactional
	public AccountingTemplate createBafogPreset() {
		var existing = templateRepo.findByNameIgnoreCaseWithLines("BAföG 50/50 Payout");
		if (existing.isPresent()) {
			return existing.get();
		}

		AccountingAccount giro = accountRepo.findByFullNameIgnoreCase("Aktiva:Barvermögen:Girokonto")
				.orElseThrow(() -> new IllegalArgumentException(
						"Account 'Aktiva:Barvermögen:Girokonto' not found. Import GCCA.csv or MYKR.csv first."));
		AccountingAccount grant = accountRepo.findByFullNameIgnoreCase("Erträge:BAFöG")
				.orElseThrow(() -> new IllegalArgumentException(
						"Account 'Erträge:BAFöG' (or 'Erträge:BAföG') not found."));
		AccountingAccount loan = accountRepo.findByFullNameIgnoreCase("Fremdkapital:Kredite:BAFöG")
				.orElseThrow(() -> new IllegalArgumentException(
						"Account 'Fremdkapital:Kredite:BAFöG' not found."));

		return createTemplate(
				"BAföG 50/50 Payout",
				"BAföG Auszahlung",
				"Splits monthly BAföG payout 50% into non-repayable grant (Income) and 50% into interest-free loan (Liability).",
				List.of(
						new TemplateLineInput(Objects.requireNonNull(giro.getId()), new BigDecimal("100.0000"), null, "Auszahlung"),
						new TemplateLineInput(Objects.requireNonNull(grant.getId()), new BigDecimal("-50.0000"), null, "Zuschuss 50%"),
						new TemplateLineInput(Objects.requireNonNull(loan.getId()), new BigDecimal("-50.0000"), null, "Darlehensanteil 50%")));
	}

	@Transactional
	public AccountingTransaction applyTemplate(
			@Nullable UUID templateId,
			@Nullable String templateName,
			@Nullable BigDecimal totalAmount,
			LocalDate entryDate,
			@Nullable String descriptionOverride,
			@Nullable String num) {

		AccountingTemplate template;
		if (templateId != null) {
			template = templateRepo.findById(templateId)
					.orElseThrow(() -> new IllegalArgumentException("Template not found: " + templateId));
		} else if (templateName != null && !templateName.isBlank()) {
			template = templateRepo.findByNameIgnoreCaseWithLines(templateName.trim())
					.orElseThrow(() -> new IllegalArgumentException("Template not found: " + templateName));
		} else {
			throw new IllegalArgumentException("Either templateId or templateName must be provided.");
		}

		List<AccountingTemplateLine> lines = template.getLines();
		if (lines.size() < 2) {
			throw new IllegalStateException("Template '" + template.getName() + "' has fewer than 2 lines.");
		}

		List<SplitInput> splits = new ArrayList<>(lines.size());
		if (template.isPercentageBased()) {
			if (totalAmount == null || totalAmount.compareTo(BigDecimal.ZERO) <= 0) {
				throw new IllegalArgumentException("A positive total amount is required for percentage-based templates.");
			}
			BigDecimal hundred = new BigDecimal("100");
			BigDecimal runningSum = BigDecimal.ZERO;
			for (int i = 0; i < lines.size(); i++) {
				AccountingTemplateLine line = lines.get(i);
				BigDecimal pct = Objects.requireNonNull(line.getPercentage());
				BigDecimal amt;
				if (i == lines.size() - 1) {
					// Absorb any ±0.01 rounding remainder on the final line to guarantee exact 0.00 balance
					amt = runningSum.negate().setScale(2, RoundingMode.HALF_UP);
				} else {
					amt = totalAmount.multiply(pct).divide(hundred, 2, RoundingMode.HALF_UP);
					runningSum = runningSum.add(amt);
				}
				splits.add(new SplitInput(Objects.requireNonNull(line.getAccount().getId()), amt, line.getMemo()));
			}
		} else {
			for (AccountingTemplateLine line : lines) {
				BigDecimal amt = Objects.requireNonNull(line.getFixedAmount()).setScale(2, RoundingMode.HALF_UP);
				splits.add(new SplitInput(Objects.requireNonNull(line.getAccount().getId()), amt, line.getMemo()));
			}
		}

		String description = (descriptionOverride != null && !descriptionOverride.isBlank())
				? descriptionOverride.trim()
				: template.getDefaultDescription();

		return accountingService.recordTransaction(entryDate, description, num, template.getNotes(), splits);
	}

	@Transactional
	public void deleteTemplate(UUID templateId) {
		if (!templateRepo.existsById(templateId)) {
			throw new IllegalArgumentException("Template not found: " + templateId);
		}
		templateRepo.deleteById(templateId);
	}
}
