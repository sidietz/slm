package de.oberamsystems.slm.controller;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingScheduledTx;
import de.oberamsystems.slm.model.AccountingScheduledTxRepository;
import de.oberamsystems.slm.model.AccountingTemplate;
import de.oberamsystems.slm.model.AccountingTemplateRepository;
import de.oberamsystems.slm.model.Contract;
import de.oberamsystems.slm.model.ContractRepository;
import de.oberamsystems.slm.model.Contractor;
import de.oberamsystems.slm.model.ContractorRepository;
import de.oberamsystems.slm.service.AccountingBookService;
import de.oberamsystems.slm.service.AccountingTemplateService;

@Controller
public class ContractController {

	Logger log = LoggerFactory.getLogger(ContractController.class);

	@Autowired
	private ContractRepository repo;

	@Autowired
	private ContractorRepository contractorRepo;

	@Autowired
	private AccountingBookService accountingBookService;

	@Autowired
	private AccountingTemplateService accountingTemplateService;

	@Autowired
	private AccountingTemplateRepository accountingTemplateRepo;

	@Autowired
	private AccountingScheduledTxRepository scheduledTxRepo;

	@GetMapping("/contracts")
	public String addContracts(@RequestParam(required = false) @Nullable Long id, Model model) {
		List<Contract> contracts = repo.findAll(Sort.by(Sort.Direction.DESC, "startDate"));
		float totalPrice = 0;

		for (Contract p : contracts) {
			if (p.isActive()) {
				totalPrice = totalPrice + p.getFee();
			}
		}

		List<AccountingTemplate> accountingTemplates = List.of();
		Integer activeFiscalYear = LocalDate.now(TimeZoneConfig.getZoneId()).getYear();
		if (accountingBookService != null && accountingTemplateService != null) {
			AccountingBook activeBook = accountingBookService.getOrCreateDefaultBook();
			UUID activeBookId = Objects.requireNonNull(activeBook.getId());
			accountingTemplates = accountingTemplateService.listTemplates(activeBookId);
			activeFiscalYear = activeBook.getFiscalYear();
		}

		Map<UUID, Long> activeScheduleCounts = new HashMap<>();
		if (scheduledTxRepo != null) {
			for (AccountingScheduledTx sched : scheduledTxRepo.findAllByOrderByNextRunDateAsc()) {
				if (sched.isActive() && sched.getTemplate().getId() != null) {
					UUID tplId = sched.getTemplate().getId();
					activeScheduleCounts.merge(tplId, 1L, Long::sum);
				}
			}
		}

		model.addAttribute("contracts", contracts);
		model.addAttribute("totalFee", totalPrice);
		Contract p = new Contract();
		p.setStartDate(LocalDate.now(TimeZoneConfig.getZoneId()));
		p.setInitialEndDate(LocalDate.now(TimeZoneConfig.getZoneId()).plusYears(1));
		p.setAutoExtension(true);
		p.setAutoExtensionMonths(1);
		p.setActive(true);
		p.setCanceled(false);
		model.addAttribute("contract", p);
		model.addAttribute("contractors", contractorRepo.findAll(Sort.by(Sort.Direction.ASC, "name")));
		model.addAttribute("accountingTemplates", accountingTemplates);
		model.addAttribute("activeFiscalYear", activeFiscalYear);
		model.addAttribute("activeScheduleCounts", activeScheduleCounts);
		return "contracts";
	}

	public String submitContracts(Contract tt, Model model) {
		return submitContracts(tt, null, model);
	}

	@PostMapping("/contracts")
	public String submitContracts(
			@ModelAttribute Contract tt,
			@RequestParam(required = false) @Nullable UUID accountingTemplateId,
			Model model) {
		LocalDate today = LocalDate.now(TimeZoneConfig.getZoneId());
		if (tt.isCanceled() && tt.getTerminationDate() == null) {
			tt.setTerminationDate(tt.getInitialEndDate() != null ? tt.getInitialEndDate() : today);
		}
		if (tt.isCanceled() && tt.getTerminationDate() != null && !tt.getTerminationDate().isAfter(today)) {
			tt.setActive(false);
		}
		if (tt.getId() != null && (tt.getId() <= 0 || !repo.existsById(tt.getId()))) {
			tt.setId(null);
		}
		if (accountingTemplateId != null && accountingTemplateRepo != null) {
			tt.setAccountingTemplate(accountingTemplateRepo.findById(accountingTemplateId).orElse(null));
		} else {
			tt.setAccountingTemplate(null);
		}
		repo.save(tt);
		return "redirect:/contracts";
	}

	@PostMapping("/contracts/{id}/book")
	@Transactional
	public String bookContract(@PathVariable Long id, RedirectAttributes redirectAttributes) {
		Contract contract = repo.findById(id).orElse(null);
		if (contract == null) {
			redirectAttributes.addFlashAttribute("errorMessage", "Contract not found.");
			return "redirect:/contracts";
		}
		AccountingTemplate template = contract.getAccountingTemplate();
		if (template == null || template.getId() == null) {
			redirectAttributes.addFlashAttribute("errorMessage",
					"Contract '" + contract.getTitle() + "' is not linked to an accounting split template.");
			return "redirect:/contracts";
		}
		try {
			AccountingTemplate loaded = accountingTemplateRepo.findById(template.getId())
					.orElseThrow(() -> new IllegalArgumentException("Linked split template no longer exists."));
			accountingBookService.assertOpen(loaded.getBook());
			BigDecimal totalAmount = loaded.isPercentageBased()
					? BigDecimal.valueOf(contract.getFee()).setScale(2, RoundingMode.HALF_UP)
					: null;
			accountingTemplateService.applyTemplate(
					loaded.getId(),
					null,
					totalAmount,
					LocalDate.now(TimeZoneConfig.getZoneId()),
					contract.getTitle(),
					null);
			redirectAttributes.addFlashAttribute("successMessage",
					"Booked '" + contract.getTitle() + "' using split template '" + loaded.getName() + "'.");
		} catch (IllegalArgumentException | IllegalStateException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/contracts";
	}

	public String terminateContract(Long id) {
		return terminateContract(id, new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap());
	}

	@PostMapping("/contracts/{id}/terminate")
	@Transactional
	public String terminateContract(@PathVariable Long id, RedirectAttributes redirectAttributes) {
		repo.findById(id).ifPresent(c -> {
			c.setActive(false);
			c.setCanceled(true);
			if (c.getTerminationDate() == null) {
				c.setTerminationDate(LocalDate.now(TimeZoneConfig.getZoneId()));
			}
			repo.save(c);

			int deactivatedSchedules = 0;
			AccountingTemplate template = c.getAccountingTemplate();
			if (template != null && template.getId() != null && scheduledTxRepo != null) {
				List<AccountingScheduledTx> activeSchedules = scheduledTxRepo
						.findByTemplateIdAndActiveTrue(template.getId());
				for (AccountingScheduledTx sched : activeSchedules) {
					sched.setActive(false);
					scheduledTxRepo.save(sched);
					deactivatedSchedules++;
				}
			}

			if (deactivatedSchedules > 0) {
				redirectAttributes.addFlashAttribute("successMessage",
						"Terminated contract '" + c.getTitle() + "' and deactivated "
								+ deactivatedSchedules + " linked scheduled transaction(s).");
			} else {
				redirectAttributes.addFlashAttribute("successMessage",
						"Terminated contract '" + c.getTitle() + "'.");
			}
		});
		return "redirect:/contracts";
	}

	@GetMapping("/contractors")
	public String addContractors(@RequestParam(required = false) @Nullable Long id, Model model) {
		model.addAttribute("contractors", contractorRepo.findAll(Sort.by(Sort.Direction.ASC, "name")));
		model.addAttribute("contractor", new Contractor());
		return "contractors";
	}

	@PostMapping("/contractors")
	public String submitContractors(@ModelAttribute Contractor ts, Model model) {
		model.addAttribute("contractors", contractorRepo.findAll(Sort.by(Sort.Direction.ASC, "name")));
		if (ts.getId() != null && (ts.getId() <= 0 || !contractorRepo.existsById(ts.getId()))) {
			ts.setId(null);
		}
		contractorRepo.save(ts);
		model.addAttribute("contractor", ts);
		return "redirect:/contractors";
	}
}
