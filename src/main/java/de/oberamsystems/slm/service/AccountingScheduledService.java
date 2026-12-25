package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountingScheduledTx;
import de.oberamsystems.slm.model.AccountingScheduledTxRepository;
import de.oberamsystems.slm.model.AccountingTemplate;
import de.oberamsystems.slm.model.AccountingTemplateRepository;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.ScheduleFrequency;

@Service
public class AccountingScheduledService {

	private static final Logger log = LoggerFactory.getLogger(AccountingScheduledService.class);

	private final AccountingScheduledTxRepository scheduledRepo;
	private final AccountingTemplateRepository templateRepo;
	private final AccountingTemplateService templateService;
	private final AccountingBookService bookService;

	public AccountingScheduledService(
			AccountingScheduledTxRepository scheduledRepo,
			AccountingTemplateRepository templateRepo,
			AccountingTemplateService templateService,
			AccountingBookService bookService) {
		this.scheduledRepo = scheduledRepo;
		this.templateRepo = templateRepo;
		this.templateService = templateService;
		this.bookService = bookService;
	}

	public List<AccountingScheduledTx> listAll() {
		return listAll(Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId()));
	}

	public List<AccountingScheduledTx> listAll(UUID bookId) {
		return scheduledRepo.findByTemplateBookIdOrderByNextRunDateAsc(bookId);
	}

	public List<AccountingScheduledTx> getDueSchedules() {
		return getDueSchedules(Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId()),
				LocalDate.now(TimeZoneConfig.getZoneId()));
	}

	public List<AccountingScheduledTx> getDueSchedules(LocalDate asOf) {
		return getDueSchedules(Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId()), asOf);
	}

	public List<AccountingScheduledTx> getDueSchedules(UUID bookId, LocalDate asOf) {
		return scheduledRepo.findByTemplateBookIdAndActiveTrueAndNextRunDateLessThanEqualOrderByNextRunDateAsc(bookId, asOf);
	}

	@Transactional
	public AccountingScheduledTx createSchedule(
			String name,
			UUID templateId,
			@Nullable BigDecimal defaultAmount,
			ScheduleFrequency frequency,
			LocalDate nextRunDate,
			@Nullable LocalDate endDate,
			@Nullable String notes) {
		return createSchedule(name, templateId, defaultAmount, frequency, nextRunDate, endDate, notes, false);
	}

	@Transactional
	public AccountingScheduledTx createSchedule(
			String name,
			UUID templateId,
			@Nullable BigDecimal defaultAmount,
			ScheduleFrequency frequency,
			LocalDate nextRunDate,
			@Nullable LocalDate endDate,
			@Nullable String notes,
			boolean autoPost) {

		String cleanName = name.trim();
		if (cleanName.isEmpty()) {
			throw new IllegalArgumentException("Schedule name is required.");
		}
		AccountingTemplate template = templateRepo.findById(templateId)
				.orElseThrow(() -> new IllegalArgumentException("Template not found: " + templateId));
		bookService.assertOpen(template.getBook());

		if (template.isPercentageBased() && (defaultAmount == null || defaultAmount.compareTo(BigDecimal.ZERO) <= 0)) {
			throw new IllegalArgumentException(
					"A positive default amount is required for percentage-based templates like '" + template.getName() + "'.");
		}
		if (endDate != null && endDate.isBefore(nextRunDate)) {
			throw new IllegalArgumentException("End date cannot be before the first run date.");
		}

		AccountingScheduledTx sched = new AccountingScheduledTx();
		sched.setName(cleanName);
		sched.setTemplate(template);
		sched.setAmount(defaultAmount != null ? defaultAmount.setScale(2, RoundingMode.HALF_UP) : null);
		sched.setFrequency(frequency);
		sched.setNextRunDate(nextRunDate);
		sched.setEndDate(endDate);
		sched.setActive(true);
		sched.setAutoPost(autoPost);
		return scheduledRepo.save(sched);
	}

	@Transactional
	public AccountingScheduledTx toggleAutoPost(UUID scheduleId) {
		AccountingScheduledTx sched = scheduledRepo.findById(scheduleId)
				.orElseThrow(() -> new IllegalArgumentException("Schedule not found: " + scheduleId));
		sched.setAutoPost(!sched.isAutoPost());
		return scheduledRepo.save(sched);
	}

	@Transactional
	public AccountingScheduledTx toggleActive(UUID scheduleId) {
		AccountingScheduledTx sched = scheduledRepo.findById(scheduleId)
				.orElseThrow(() -> new IllegalArgumentException("Schedule not found: " + scheduleId));
		sched.setActive(!sched.isActive());
		return scheduledRepo.save(sched);
	}

	@Transactional
	public void deleteSchedule(UUID scheduleId) {
		if (!scheduledRepo.existsById(scheduleId)) {
			throw new IllegalArgumentException("Schedule not found: " + scheduleId);
		}
		scheduledRepo.deleteById(scheduleId);
	}

	@Transactional
	public AccountingTransaction postSchedule(UUID scheduleId) {
		AccountingScheduledTx sched = scheduledRepo.findById(scheduleId)
				.orElseThrow(() -> new IllegalArgumentException("Schedule not found: " + scheduleId));

		LocalDate runDate = sched.getNextRunDate();
		AccountingTransaction tx = templateService.applyTemplate(
				Objects.requireNonNull(sched.getTemplate().getId()),
				null,
				sched.getAmount(),
				runDate,
				sched.getName(),
				null);

		sched.setLastRunDate(runDate);
		LocalDate next = sched.getFrequency().advance(runDate);
		sched.setNextRunDate(next);
		if (sched.getEndDate() != null && next.isAfter(sched.getEndDate())) {
			sched.setActive(false);
		}
		scheduledRepo.save(sched);
		return tx;
	}

	@Transactional
	public List<AccountingTransaction> postAllDue() {
		return postAllDue(Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId()),
				LocalDate.now(TimeZoneConfig.getZoneId()));
	}

	@Transactional
	public List<AccountingTransaction> postAllDue(LocalDate asOf) {
		return postAllDue(Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId()), asOf);
	}

	@Transactional
	public List<AccountingTransaction> postAllDue(UUID bookId, LocalDate asOf) {
		List<AccountingTransaction> posted = new ArrayList<>();
		List<AccountingScheduledTx> due = scheduledRepo
				.findByTemplateBookIdAndActiveTrueAndNextRunDateLessThanEqualOrderByNextRunDateAsc(bookId, asOf);
		for (AccountingScheduledTx sched : due) {
			posted.add(postSchedule(Objects.requireNonNull(sched.getId())));
		}
		return posted;
	}

	@Transactional
	public List<AccountingTransaction> postDueAutoSchedules() {
		return postDueAutoSchedules(LocalDate.now(TimeZoneConfig.getZoneId()));
	}

	@Transactional
	public List<AccountingTransaction> postDueAutoSchedules(LocalDate asOf) {
		List<AccountingTransaction> posted = new ArrayList<>();
		List<AccountingScheduledTx> due = scheduledRepo
				.findByActiveTrueAndAutoPostTrueAndNextRunDateLessThanEqualOrderByNextRunDateAsc(asOf);
		for (AccountingScheduledTx sched : due) {
			if (sched.getTemplate().getBook().isClosed()) {
				continue;
			}
			try {
				posted.add(postSchedule(Objects.requireNonNull(sched.getId())));
			} catch (Exception ex) {
				log.warn("Auto-post failed for scheduled transaction '{}': {}", sched.getName(), ex.getMessage());
			}
		}
		return posted;
	}
}
