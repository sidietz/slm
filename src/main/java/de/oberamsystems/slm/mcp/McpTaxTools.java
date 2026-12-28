package de.oberamsystems.slm.mcp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.model.CareInsuranceType;
import de.oberamsystems.slm.model.Employer;
import de.oberamsystems.slm.model.EmployerRepository;
import de.oberamsystems.slm.model.EmploymentType;
import de.oberamsystems.slm.model.HealthInsuranceType;
import de.oberamsystems.slm.model.InsurancePeriod;
import de.oberamsystems.slm.model.PayType;
import de.oberamsystems.slm.model.PensionInsuranceType;
import de.oberamsystems.slm.model.SalaryPeriod;
import de.oberamsystems.slm.model.SpecialPayment;
import de.oberamsystems.slm.model.SpecialPaymentType;
import de.oberamsystems.slm.model.TaxItem;
import de.oberamsystems.slm.model.TaxItemDirection;
import de.oberamsystems.slm.model.TaxYearParameters;
import de.oberamsystems.slm.model.WorkingContract;
import de.oberamsystems.slm.service.AnnualTaxDeclarationService;
import de.oberamsystems.slm.service.AnnualTaxDeclarationService.AnnualTaxResult;
import de.oberamsystems.slm.service.InsurancePeriodService;
import de.oberamsystems.slm.service.PayrollAccountingService;
import de.oberamsystems.slm.service.PayrollAccountingService.PayrollComponent;
import de.oberamsystems.slm.service.PayrollAccountingService.PayslipBookingResult;
import de.oberamsystems.slm.service.PayrollTaxService;
import de.oberamsystems.slm.service.PayrollTaxService.PayrollBreakdown;
import de.oberamsystems.slm.service.PayrollTaxService.TaxSummaryReport;
import de.oberamsystems.slm.service.TaxItemService;
import de.oberamsystems.slm.service.WorkingContractService;
import de.oberamsystems.slm.util.SalaryTimeRange;

@Service
public class McpTaxTools {

	private final WorkingContractService contractService;
	private final InsurancePeriodService insurancePeriodService;
	private final PayrollTaxService payrollTaxService;
	private final PayrollAccountingService payrollAccountingService;
	private final TaxItemService taxItemService;
	private final AnnualTaxDeclarationService annualTaxDeclarationService;
	private final EmployerRepository employerRepo;

	public McpTaxTools(
			WorkingContractService contractService,
			InsurancePeriodService insurancePeriodService,
			PayrollTaxService payrollTaxService,
			PayrollAccountingService payrollAccountingService,
			TaxItemService taxItemService,
			AnnualTaxDeclarationService annualTaxDeclarationService,
			EmployerRepository employerRepo) {
		this.contractService = contractService;
		this.insurancePeriodService = insurancePeriodService;
		this.payrollTaxService = payrollTaxService;
		this.payrollAccountingService = payrollAccountingService;
		this.taxItemService = taxItemService;
		this.annualTaxDeclarationService = annualTaxDeclarationService;
		this.employerRepo = employerRepo;
	}

	@Tool(description = "List all person-level health & care insurance periods (GKV/PKV, Krankenkasse, Zusatzbeitrag) ordered by validFrom descending")
	public List<Map<String, Object>> listInsurancePeriods() {
		List<Map<String, Object>> out = new ArrayList<>();
		for (InsurancePeriod ip : insurancePeriodService.listAllPeriods()) {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("id", ip.getId() != null ? ip.getId().toString() : null);
			m.put("providerName", ip.getProviderName());
			m.put("active", ip.isActive());
			m.put("validFrom", ip.getValidFrom().toString());
			m.put("validTo", ip.getValidTo() != null ? ip.getValidTo().toString() : null);
			m.put("healthInsuranceType", ip.getHealthInsuranceType().name());
			m.put("gkvZusatzbeitragPct", ip.getGkvZusatzbeitragPct());
			m.put("pkvMonthlyEmployee", ip.getPkvMonthlyEmployee());
			m.put("careInsuranceType", ip.getCareInsuranceType().name());
			m.put("ppvMonthlyEmployee", ip.getPpvMonthlyEmployee());
			m.put("selfPaidStudentKvPvMonthly", ip.getSelfPaidStudentKvPvMonthly());
			out.add(m);
		}
		return out;
	}

	@Tool(description = "Add a new person-level health/care insurance period (e.g. switch from AOK to TK or update GKV Zusatzbeitrag), automatically closing the previous active period")
	public Map<String, Object> addInsurancePeriod(
			@ToolParam(description = "Provider / Krankenkasse name (e.g. Techniker Krankenkasse (TK), AOK Bayern)") String providerName,
			@ToolParam(description = "Effective date YYYY-MM-DD") String validFrom,
			@ToolParam(description = "Health insurance type: GKV, PKV, or NONE (default GKV)", required = false) @Nullable String healthInsuranceType,
			@ToolParam(description = "GKV Zusatzbeitrag percentage (e.g. 2.45 for TK)", required = false) @Nullable BigDecimal gkvZusatzbeitragPct,
			@ToolParam(description = "PKV monthly employee share in EUR", required = false) @Nullable BigDecimal pkvMonthlyEmployee,
			@ToolParam(description = "Care insurance type: GPV, PPV, or NONE (default GPV)", required = false) @Nullable String careInsuranceType,
			@ToolParam(description = "PPV monthly employee share in EUR", required = false) @Nullable BigDecimal ppvMonthlyEmployee,
			@ToolParam(description = "Self-paid monthly student KV/PV in EUR under WERKSTUDENT", required = false) @Nullable BigDecimal selfPaidStudentKvPvMonthly,
			@ToolParam(description = "Optional notes", required = false) @Nullable String notes) {
		InsurancePeriod ip = insurancePeriodService.addInsurancePeriod(
				providerName,
				healthInsuranceType != null ? HealthInsuranceType.valueOf(healthInsuranceType.trim().toUpperCase(Locale.ROOT)) : HealthInsuranceType.GKV,
				gkvZusatzbeitragPct,
				pkvMonthlyEmployee,
				careInsuranceType != null ? CareInsuranceType.valueOf(careInsuranceType.trim().toUpperCase(Locale.ROOT)) : CareInsuranceType.GPV,
				ppvMonthlyEmployee,
				selfPaidStudentKvPvMonthly,
				LocalDate.parse(validFrom),
				notes);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", String.valueOf(ip.getId()));
		res.put("providerName", ip.getProviderName());
		res.put("validFrom", ip.getValidFrom().toString());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "List all working contracts (active first, then start date descending) including their active salary period")
	public List<Map<String, Object>> listWorkingContracts(
			@ToolParam(description = "If true, return only active contracts (default false)", required = false) @Nullable Boolean activeOnly) {
		List<WorkingContract> list = Boolean.TRUE.equals(activeOnly)
				? contractService.listActiveContracts()
				: contractService.listAllContracts();

		List<Map<String, Object>> out = new ArrayList<>();
		for (WorkingContract c : list) {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("id", c.getId() != null ? c.getId().toString() : null);
			m.put("title", c.getTitle());
			m.put("employerId", c.getEmployer() != null ? c.getEmployer().getId() : null);
			m.put("employerName", c.getEmployer() != null ? c.getEmployer().getName() : null);
			m.put("active", c.isActive());
			m.put("startDate", c.getStartDate().toString());
			m.put("endDate", c.getEndDate() != null ? c.getEndDate().toString() : null);
			m.put("employmentType", c.getEmploymentType().name());
			m.put("taxClass", c.getTaxClass());
			m.put("federalState", c.getFederalState());
			m.put("pensionInsuranceType", c.getPensionInsuranceType().name());
			if (c.getId() != null) {
				contractService.findActiveSalaryPeriod(c.getId()).ifPresent(sp -> {
					m.put("activeSalaryPeriodId", sp.getId() != null ? sp.getId().toString() : null);
					m.put("payType", sp.getPayType().name());
					m.put("hourlyRate", sp.getHourlyRate());
					m.put("monthlyGross", sp.getMonthlyGross());
				});
			}
			out.add(m);
		}
		return out;
	}

	@Tool(description = "Create a new working contract with its initial active salary period (use listEmployers to look up employerId)")
	public Map<String, Object> createWorkingContract(
			@ToolParam(description = "Employer ID (use listEmployers to look up)") Long employerId,
			@ToolParam(description = "Contract title (e.g. Werkstudent Software Dev)") String title,
			@ToolParam(description = "Start date YYYY-MM-DD") String startDate,
			@ToolParam(description = "Employment type: REGULAR, WERKSTUDENT, MINIJOB, or MIDIJOB (default REGULAR)", required = false) @Nullable String employmentType,
			@ToolParam(description = "Pay type: HOURLY or MONTHLY_FIXED (default HOURLY)", required = false) @Nullable String payType,
			@ToolParam(description = "Hourly rate in EUR (required if payType is HOURLY)", required = false) @Nullable BigDecimal hourlyRate,
			@ToolParam(description = "Monthly gross salary in EUR (required if payType is MONTHLY_FIXED)", required = false) @Nullable BigDecimal monthlyGross,
			@ToolParam(description = "German Steuerklasse 1-6 (default 1)", required = false) @Nullable Integer taxClass,
			@ToolParam(description = "Federal state 2-letter code e.g. BY, BW, NW, SN (default BY)", required = false) @Nullable String federalState,
			@ToolParam(description = "Church tax enabled (default false)", required = false) @Nullable Boolean churchTax,
			@ToolParam(description = "Minijob 2% Pauschalsteuer paid by employer (default false)", required = false) @Nullable Boolean minijobPauschalsteuer,
			@ToolParam(description = "Pension insurance: GRV, MINIJOB_OPT_OUT, or NONE (default GRV)", required = false) @Nullable String pensionInsuranceType) {

		Employer emp = employerRepo.findById(employerId)
				.orElseThrow(() -> new IllegalArgumentException("Employer not found: " + employerId));

		WorkingContract c = new WorkingContract();
		c.setEmployer(emp);
		c.setTitle(title);
		c.setStartDate(LocalDate.parse(startDate));
		c.setActive(true);
		c.setEmploymentType(employmentType != null ? EmploymentType.valueOf(employmentType.trim().toUpperCase(Locale.ROOT)) : EmploymentType.REGULAR);
		c.setTaxClass(taxClass != null ? taxClass.shortValue() : (short) 1);
		c.setFederalState(federalState != null && !federalState.isBlank() ? federalState.trim().toUpperCase(Locale.ROOT) : "BY");
		c.setChurchTax(Boolean.TRUE.equals(churchTax));
		c.setMinijobPauschalsteuer(Boolean.TRUE.equals(minijobPauschalsteuer));
		c.setPensionInsuranceType(pensionInsuranceType != null ? PensionInsuranceType.valueOf(pensionInsuranceType.trim().toUpperCase(Locale.ROOT)) : PensionInsuranceType.GRV);

		PayType pt = payType != null ? PayType.valueOf(payType.trim().toUpperCase(Locale.ROOT)) : PayType.HOURLY;
		WorkingContract saved = contractService.createContractWithInitialPeriod(c, pt, hourlyRate, monthlyGross, "Initial salary period");

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", String.valueOf(saved.getId()));
		res.put("title", saved.getTitle());
		res.put("employmentType", saved.getEmploymentType().name());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Add a new salary period (wage increase) to an existing working contract, automatically closing the previous active period")
	public Map<String, Object> addSalaryPeriod(
			@ToolParam(description = "Working contract UUID (use listWorkingContracts to look up)") String workingContractId,
			@ToolParam(description = "Effective date YYYY-MM-DD (must be after current active period's validFrom)") String validFrom,
			@ToolParam(description = "Pay type: HOURLY or MONTHLY_FIXED") String payType,
			@ToolParam(description = "New hourly rate in EUR (for HOURLY)", required = false) @Nullable BigDecimal hourlyRate,
			@ToolParam(description = "New monthly gross in EUR (for MONTHLY_FIXED)", required = false) @Nullable BigDecimal monthlyGross,
			@ToolParam(description = "Optional notes", required = false) @Nullable String notes) {
		SalaryPeriod sp = contractService.addSalaryPeriod(
				UUID.fromString(workingContractId.trim()),
				PayType.valueOf(payType.trim().toUpperCase(Locale.ROOT)),
				hourlyRate,
				monthlyGross,
				LocalDate.parse(validFrom),
				notes);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", String.valueOf(sp.getId()));
		res.put("validFrom", sp.getValidFrom().toString());
		res.put("payType", sp.getPayType().name());
		res.put("hourlyRate", sp.getHourlyRate());
		res.put("monthlyGross", sp.getMonthlyGross());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Record a special payment (WEIHNACHTSGELD, URLAUBSGELD, BONUS, OVERTIME_PAYOUT, OTHER) for a working contract")
	public Map<String, Object> logSpecialPayment(
			@ToolParam(description = "Working contract UUID (use listWorkingContracts to look up)") String workingContractId,
			@ToolParam(description = "Type: WEIHNACHTSGELD, URLAUBSGELD, BONUS, OVERTIME_PAYOUT, or OTHER") String paymentType,
			@ToolParam(description = "Payment date YYYY-MM-DD") String paymentDate,
			@ToolParam(description = "Gross amount in EUR") BigDecimal grossAmount,
			@ToolParam(description = "Optional overtime hours (for OVERTIME_PAYOUT)", required = false) @Nullable BigDecimal overtimeHours,
			@ToolParam(description = "Whether taxed as Einmalbezug (§ 39b Abs. 3 EStG); default true except false for OVERTIME_PAYOUT", required = false) @Nullable Boolean einmalbezug,
			@ToolParam(description = "Optional description", required = false) @Nullable String description) {
		SpecialPaymentType type = SpecialPaymentType.valueOf(paymentType.trim().toUpperCase(Locale.ROOT));
		boolean isEinmal = einmalbezug != null ? einmalbezug : (type != SpecialPaymentType.OVERTIME_PAYOUT);
		SpecialPayment sp = contractService.addSpecialPayment(
				UUID.fromString(workingContractId.trim()),
				type,
				LocalDate.parse(paymentDate),
				grossAmount,
				overtimeHours,
				isEinmal,
				description);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", String.valueOf(sp.getId()));
		res.put("paymentType", sp.getPaymentType().name());
		res.put("grossAmountEur", sp.getGrossAmount());
		res.put("einmalbezug", sp.isEinmalbezug());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Calculate German Brutto-Netto payroll taxes (Lohnsteuer, Soli, Kirchensteuer) and social insurance (RV, AV, KV, PV) across working contracts for a duration range")
	public Map<String, Object> getPayrollTaxSummary(
			@ToolParam(description = "Duration range: THIS_MONTH (default), LAST_MONTH, THIS_QUARTER, LAST_QUARTER, THIS_YEAR, LAST_YEAR, or TOTAL", required = false) @Nullable String range,
			@ToolParam(description = "Optional working contract UUID to filter by", required = false) @Nullable String workingContractId) {
		SalaryTimeRange timeRange = SalaryTimeRange.fromParam(range);
		UUID cId = (workingContractId != null && !workingContractId.isBlank()) ? UUID.fromString(workingContractId.trim()) : null;
		TaxSummaryReport report = payrollTaxService.calculateTaxSummary(timeRange, cId);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("range", report.range().name());
		res.put("window", report.windowLabel());
		res.put("taxYear", report.taxYear());
		res.put("totalGrossEur", report.totalGross());
		res.put("totalRegularGrossEur", report.totalRegularGross());
		res.put("totalSpecialPaymentGrossEur", report.totalSpecialPaymentGross());
		res.put("totalTaxesEur", report.totalTaxes());
		res.put("totalSocialInsuranceEur", report.totalSocialInsurance());
		res.put("totalNetPayrollEur", report.totalNetPayroll());
		res.put("totalSelfPaidStudentKvPvEur", report.totalSelfPaidStudentKvPv());
		res.put("totalNetAfterStudentKvPvEur", report.totalNetAfterStudentKvPv());

		List<Map<String, Object>> contracts = new ArrayList<>();
		for (PayrollBreakdown bd : report.contractBreakdowns()) {
			Map<String, Object> cm = new LinkedHashMap<>();
			cm.put("contractId", bd.contractId() != null ? bd.contractId().toString() : null);
			cm.put("contractTitle", bd.contractTitle());
			cm.put("employerName", bd.employerName());
			cm.put("employmentType", bd.employmentType().name());
			cm.put("taxClass", bd.taxClass());
			cm.put("insuranceProvider", bd.insuranceProviderLabel());
			cm.put("midijobApplied", bd.midijobApplied());
			cm.put("totalGrossEur", bd.totalGross());
			cm.put("lohnsteuerEur", bd.lohnsteuer());
			cm.put("solidariteatszuschlagEur", bd.solidariteatszuschlag());
			cm.put("kirchensteuerEur", bd.kirchensteuer());
			cm.put("rvEmployeeEur", bd.rvEmployee());
			cm.put("avEmployeeEur", bd.avEmployee());
			cm.put("kvEmployeeEur", bd.kvEmployee());
			cm.put("pvEmployeeEur", bd.pvEmployee());
			cm.put("netPayrollEur", bd.netPayroll());
			cm.put("selfPaidStudentKvPvEur", bd.selfPaidStudentKvPv());
			cm.put("netAfterStudentKvPvEur", bd.netAfterStudentKvPv());
			contracts.add(cm);
		}
		res.put("contracts", contracts);
		return res;
	}

	@Tool(description = "List all configured German statutory tax year parameters (Grundfreibetrag, Minijob/Midijob limits, BBG, SV rates)")
	public List<Map<String, Object>> listTaxYearParameters() {
		List<Map<String, Object>> out = new ArrayList<>();
		for (TaxYearParameters p : payrollTaxService.listAllTaxYearParameters()) {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("taxYear", p.getTaxYear());
			m.put("grundfreibetrag", p.getGrundfreibetrag());
			m.put("minijobLimitMonthly", p.getMinijobLimitMonthly());
			m.put("midijobLimitMonthly", p.getMidijobLimitMonthly());
			m.put("bbgKvPvMonthly", p.getBbgKvPvMonthly());
			m.put("bbgRvAvMonthly", p.getBbgRvAvMonthly());
			m.put("rvTotalRatePct", p.getRvTotalRatePct());
			m.put("avTotalRatePct", p.getAvTotalRatePct());
			m.put("gkvBaseRatePct", p.getGkvBaseRatePct());
			m.put("gpvBaseRatePct", p.getGpvBaseRatePct());
			out.add(m);
		}
		return out;
	}

	@Tool(description = "List tax-relevant income and expense items for a given tax year (optionally filtered by direction: INCOME or EXPENSE, and/or uncategorized items only)")
	public List<Map<String, Object>> listTaxItems(
			@ToolParam(description = "Tax year (e.g. 2026)") int taxYear,
			@ToolParam(description = "Optional direction filter: INCOME or EXPENSE", required = false) @Nullable String direction,
			@ToolParam(description = "If true, return only uncategorized items (default false)", required = false) @Nullable Boolean uncategorizedOnly) {
		TaxItemDirection dir = (direction != null && !direction.isBlank())
				? TaxItemDirection.valueOf(direction.trim().toUpperCase(Locale.ROOT))
				: null;
		boolean onlyUncategorized = Boolean.TRUE.equals(uncategorizedOnly);
		List<Map<String, Object>> out = new ArrayList<>();
		for (TaxItem item : taxItemService.listItems(taxYear, dir, onlyUncategorized)) {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("id", item.getId() != null ? item.getId().toString() : null);
			m.put("taxYear", item.getTaxYear());
			m.put("direction", item.getDirection().name());
			m.put("entryDate", item.getEntryDate().toString());
			m.put("amountEur", item.getAmount());
			m.put("deductiblePct", item.getDeductiblePct());
			m.put("effectiveAmountEur", item.getEffectiveAmount());
			m.put("anlageCode", item.getAnlageCode());
			m.put("categoryCode", item.getCategoryCode());
			m.put("subcategoryCode", item.getSubcategoryCode());
			m.put("description", item.getDescription());
			out.add(m);
		}
		return out;
	}

	@Tool(description = "Mark or unmark an AccountingSplit as tax-relevant (automatically syncs a TaxItem in /tax-items)")
	public Map<String, Object> markSplitTaxRelevant(
			@ToolParam(description = "AccountingSplit UUID") String splitId,
			@ToolParam(description = "true to mark tax-relevant, false to unmark") boolean taxRelevant) {
		var itemOpt = taxItemService.setSplitTaxRelevant(UUID.fromString(splitId.trim()), taxRelevant);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("splitId", splitId);
		res.put("taxRelevant", taxRelevant);
		res.put("taxItemId", itemOpt.map(i -> String.valueOf(i.getId())).orElse(null));
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Assign a 2-level ELSTER tax subcategory (e.g. ARBEITSMITTEL, SPENDEN_PARTEIEN, ZINSEN, BRUTTOARBEITSLOHN) and optional deductible percentage to a TaxItem")
	public Map<String, Object> categorizeTaxItem(
			@ToolParam(description = "TaxItem UUID (use listTaxItems to look up)") String taxItemId,
			@ToolParam(description = "Subcategory code (e.g. ARBEITSMITTEL, SPENDEN_GEMEINNUETZIG, SPENDEN_PARTEIEN, RV_BEITRAG, BASIS_KV, ZINSEN, DIVIDENDEN, LOHNSTEUERBESCHEINIGUNG)") String subcategoryCode,
			@ToolParam(description = "Deductible percentage 0-100 (optional)", required = false) @Nullable BigDecimal deductiblePct,
			@ToolParam(description = "Optional notes", required = false) @Nullable String notes) {
		TaxItem updated = taxItemService.categorizeItem(
				UUID.fromString(taxItemId.trim()), subcategoryCode, deductiblePct, notes);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", String.valueOf(updated.getId()));
		res.put("anlageCode", updated.getAnlageCode());
		res.put("categoryCode", updated.getCategoryCode());
		res.put("subcategoryCode", updated.getSubcategoryCode());
		res.put("effectiveAmountEur", updated.getEffectiveAmount());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Create a standalone manual TaxItem for a given year (e.g. Arbeitsmittel, Spende, Zinsen, Lohnsteuerbescheinigung)")
	public Map<String, Object> createManualTaxItem(
			@ToolParam(description = "Direction: INCOME or EXPENSE") String direction,
			@ToolParam(description = "Entry date YYYY-MM-DD") String entryDate,
			@ToolParam(description = "Gross amount in EUR") BigDecimal amount,
			@ToolParam(description = "Subcategory code (e.g. ARBEITSMITTEL, SPENDEN_PARTEIEN, ZINSEN)") String subcategoryCode,
			@ToolParam(description = "Description") String description,
			@ToolParam(description = "Deductible percentage 0-100 (default 100)", required = false) @Nullable BigDecimal deductiblePct,
			@ToolParam(description = "Optional notes", required = false) @Nullable String notes) {
		TaxItem item = taxItemService.createManualItem(
				TaxItemDirection.valueOf(direction.trim().toUpperCase(Locale.ROOT)),
				LocalDate.parse(entryDate),
				amount,
				deductiblePct,
				subcategoryCode,
				description,
				notes);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", String.valueOf(item.getId()));
		res.put("taxYear", item.getTaxYear());
		res.put("anlageCode", item.getAnlageCode());
		res.put("effectiveAmountEur", item.getEffectiveAmount());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Calculate the German annual income tax declaration (Einkommensteuererklärung) for a tax year across all registered Anlagen (Anlage N, Sonderausgaben, Vorsorgeaufwand, KAP)")
	public Map<String, Object> calculateAnnualTaxDeclaration(
			@ToolParam(description = "Tax year (e.g. 2026)") int taxYear) {
		AnnualTaxResult r = annualTaxDeclarationService.calculateForYear(taxYear);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("taxYear", r.taxYear());
		res.put("filingStatus", r.declaration().getFilingStatus().name());
		res.put("summeDerEinkuenfteEur", r.summeDerEinkuenfte());
		res.put("totalDeductionsEur", r.totalDeductionsFromGdE());
		res.put("zuVersteuerndesEinkommenEur", r.zuVersteuerndesEinkommen());
		res.put("baseEinkommensteuerEur", r.baseEinkommensteuer());
		res.put("kapTaxAppliedEur", r.kapTaxApplied());
		res.put("kapGuenstigerpruefungApplied", r.kapGuenstigerpruefungApplied());
		res.put("kinderfreibetragApplied", r.kinderfreibetragApplied());
		res.put("riesterGuenstigerpruefungApplied", r.riesterGuenstigerpruefungApplied());
		res.put("directTaxCreditsEur", r.directTaxCredits());
		res.put("festgesetzteEStEur", r.festgesetzteESt());
		res.put("solidariteatszuschlagEur", r.solidariteatszuschlag());
		res.put("kirchensteuerEur", r.kirchensteuer());
		res.put("totalAnnualTaxLiabilityEur", r.totalAnnualTaxLiability());
		res.put("totalWithheldTaxesEur", r.totalWithheldTaxes());
		res.put("estimatedBalanceEur", r.estimatedBalance());
		res.put("isRefund", r.isRefund());
		return res;
	}

	@Tool(description = "List all configured Payroll component -> Accounting account mappings (NET_PAY, REGULAR_GROSS, SPECIAL_GROSS, LOHNSTEUER, SOLI, KIRCHENSTEUER, KV, PV, RV, AV, STUDENT_KV_PV)")
	public List<Map<String, Object>> listPayrollAccountMappings() {
		Map<PayrollComponent, String> mappings = payrollAccountingService.getMappingsMap();
		List<Map<String, Object>> out = new ArrayList<>();
		for (PayrollComponent comp : PayrollComponent.values()) {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("componentKey", comp.name());
			m.put("displayName", comp.getDisplayName());
			m.put("accountFullName", mappings.get(comp));
			m.put("taxRelevantComponent", comp.isTaxRelevantComponent());
			out.add(m);
		}
		return out;
	}

	@Tool(description = "Update the Accounting account mapping for a Payroll component (e.g. LOHNSTEUER -> Aufwendungen:Steuern:Einkommensteuer)")
	public Map<String, Object> setPayrollAccountMapping(
			@ToolParam(description = "Payroll component key (NET_PAY, REGULAR_GROSS, SPECIAL_GROSS, LOHNSTEUER, SOLI, KIRCHENSTEUER, KV, PV, RV, AV, STUDENT_KV_PV)") String componentKey,
			@ToolParam(description = "Target Accounting account fullName") String accountFullName) {
		PayrollComponent comp = PayrollComponent.fromKey(componentKey);
		var saved = payrollAccountingService.saveMapping(comp, accountFullName);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("componentKey", saved.getComponentKey());
		res.put("accountFullName", saved.getAccountFullName());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Book a contract's monthly Brutto-Netto payslip as a balanced multi-split transaction in /accounting (and optionally flag tax/SV splits as tax_relevant for /tax-items)")
	public Map<String, Object> bookMonthlyPayslipInAccounting(
			@ToolParam(description = "UUID of the WorkingContract (resolve via listWorkingContracts)") String contractId,
			@ToolParam(description = "Calendar year (e.g. 2026)") int year,
			@ToolParam(description = "Calendar month (1-12)") int month,
			@ToolParam(description = "Optional booking date YYYY-MM-DD (defaults to end of month)", required = false) @Nullable String entryDate,
			@ToolParam(description = "If true (default), mark gross/tax/SV splits as tax_relevant for /tax-items", required = false) @Nullable Boolean markTaxRelevant,
			@ToolParam(description = "If true (default), also book self-paid Student KV/PV as a separate 2-split transaction when applicable", required = false) @Nullable Boolean bookSelfPaidStudentKvPv) {
		UUID cid = UUID.fromString(contractId.trim());
		YearMonth ym = YearMonth.of(year, month);
		LocalDate date = (entryDate != null && !entryDate.isBlank()) ? LocalDate.parse(entryDate.trim()) : null;
		boolean markTax = markTaxRelevant == null || markTaxRelevant;
		boolean bookStu = bookSelfPaidStudentKvPv == null || bookSelfPaidStudentKvPv;

		PayslipBookingResult res = payrollAccountingService.bookMonthlyPayslip(cid, ym, date, markTax, bookStu, false);
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("payslipTransactionId", res.payslipTransactionId().toString());
		out.put("studentKvTransactionId", res.studentKvTransactionId() != null ? res.studentKvTransactionId().toString() : null);
		out.put("txNum", res.txNum());
		out.put("month", res.month().toString());
		out.put("entryDate", res.entryDate().toString());
		out.put("splitsCreated", res.splitsCreated());
		out.put("taxRelevantSplitsMarked", res.taxRelevantSplitsMarked());
		out.put("totalGrossEur", res.totalGross());
		out.put("netPayrollEur", res.netPayroll());
		out.put("status", "SUCCESS");
		return out;
	}
}
