package de.oberamsystems.slm.controller;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.TaxYearParameters;
import de.oberamsystems.slm.service.PayrollAccountingService;
import de.oberamsystems.slm.service.PayrollAccountingService.PayrollComponent;
import de.oberamsystems.slm.service.PayrollAccountingService.PayslipBookingResult;
import de.oberamsystems.slm.service.PayrollTaxService;
import de.oberamsystems.slm.service.PayrollTaxService.PayrollBreakdown;
import de.oberamsystems.slm.service.PayrollTaxService.TaxSummaryReport;
import de.oberamsystems.slm.service.WorkingContractService;
import de.oberamsystems.slm.util.SalaryTimeRange;

@Controller
@RequestMapping("/tax")
public class TaxController {

	private final PayrollTaxService payrollTaxService;
	private final WorkingContractService contractService;
	private final PayrollAccountingService payrollAccountingService;

	public TaxController(
			PayrollTaxService payrollTaxService,
			WorkingContractService contractService,
			PayrollAccountingService payrollAccountingService) {
		this.payrollTaxService = payrollTaxService;
		this.contractService = contractService;
		this.payrollAccountingService = payrollAccountingService;
	}

	@GetMapping
	public String taxOverview(
			@RequestParam(name = "range", required = false) @Nullable String rangeParam,
			@RequestParam(name = "contractId", required = false) @Nullable UUID contractId,
			Model model) {

		SalaryTimeRange activeRange = SalaryTimeRange.fromParam(rangeParam);
		TaxSummaryReport report = payrollTaxService.calculateTaxSummary(activeRange, contractId);

		YearMonth defaultBookingMonth = resolveDefaultBookingMonth(activeRange);
		Map<UUID, Boolean> bookedStatusByContract = new HashMap<>();
		for (PayrollBreakdown bd : report.contractBreakdowns()) {
			if (bd.contractId() != null) {
				bookedStatusByContract.put(
						bd.contractId(),
						payrollAccountingService.isPayslipBooked(bd.contractId(), defaultBookingMonth));
			}
		}

		model.addAttribute("report", report);
		model.addAttribute("timeRanges", SalaryTimeRange.values());
		model.addAttribute("activeRange", activeRange.name());
		model.addAttribute("contracts", contractService.listAllContracts());
		model.addAttribute("selectedContractId", contractId);
		model.addAttribute("taxYearParameters", payrollTaxService.listAllTaxYearParameters());
		model.addAttribute("newTaxYearParams", new TaxYearParameters());

		model.addAttribute("payrollComponents", PayrollComponent.values());
		model.addAttribute("payrollMappings", payrollAccountingService.getMappingsMap());
		model.addAttribute("postableAccounts", payrollAccountingService.listPostableAccountsInActiveBook());
		model.addAttribute("defaultBookingMonth", defaultBookingMonth.toString());
		model.addAttribute("defaultBookingDate", defaultBookingMonth.atEndOfMonth().toString());
		model.addAttribute("bookedStatusByContract", bookedStatusByContract);

		return "tax";
	}

	@PostMapping("/parameters")
	public String saveTaxYearParameters(
			@ModelAttribute TaxYearParameters params,
			RedirectAttributes redirectAttributes) {
		payrollTaxService.saveTaxYearParameters(params);
		redirectAttributes.addFlashAttribute("successMessage",
				"Saved tax parameters for year " + params.getTaxYear() + ".");
		return "redirect:/tax";
	}

	@PostMapping("/book-payslip")
	public String bookMonthlyPayslip(
			@RequestParam UUID contractId,
			@RequestParam String bookingMonth,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate entryDate,
			@RequestParam(defaultValue = "true") boolean markTaxRelevant,
			@RequestParam(defaultValue = "true") boolean bookSelfPaidStudentKvPv,
			@RequestParam(defaultValue = "false") boolean allowDuplicate,
			@RequestParam(required = false) @Nullable String range,
			RedirectAttributes redirectAttributes) {
		try {
			YearMonth ym = YearMonth.parse(bookingMonth.trim());
			PayslipBookingResult res = payrollAccountingService.bookMonthlyPayslip(
					contractId, ym, entryDate, markTaxRelevant, bookSelfPaidStudentKvPv, allowDuplicate);
			String msg = String.format(
					"Booked %s payslip in Accounting (%d splits, %d flagged tax-relevant for /tax-items%s).",
					res.month(),
					res.splitsCreated(),
					res.taxRelevantSplitsMarked(),
					res.studentKvTransactionId() != null ? ", plus separate Student KV/PV entry" : "");
			redirectAttributes.addFlashAttribute("successMessage", msg);
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Payslip booking failed: " + ex.getMessage());
		}
		if (range != null && !range.isBlank()) {
			redirectAttributes.addAttribute("range", range);
		}
		return "redirect:/tax";
	}

	@PostMapping("/mappings")
	public String savePayrollMappings(
			@RequestParam Map<String, String> allParams,
			@RequestParam(required = false) @Nullable String range,
			RedirectAttributes redirectAttributes) {
		try {
			int updated = 0;
			for (PayrollComponent comp : PayrollComponent.values()) {
				String val = allParams.get("map_" + comp.name());
				if (val != null && !val.isBlank()) {
					payrollAccountingService.saveMapping(comp, val);
					updated++;
				}
			}
			redirectAttributes.addFlashAttribute("successMessage",
					"Saved " + updated + " payroll accounting mapping(s).");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to save mappings: " + ex.getMessage());
		}
		if (range != null && !range.isBlank()) {
			redirectAttributes.addAttribute("range", range);
		}
		return "redirect:/tax";
	}

	private static YearMonth resolveDefaultBookingMonth(SalaryTimeRange activeRange) {
		YearMonth current = YearMonth.now(TimeZoneConfig.getZoneId());
		if (activeRange == SalaryTimeRange.LAST_MONTH) {
			return current.minusMonths(1);
		}
		return current;
	}
}
