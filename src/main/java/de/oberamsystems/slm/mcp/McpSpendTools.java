package de.oberamsystems.slm.mcp;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingSplitRepository;
import de.oberamsystems.slm.model.AccountingTemplate;
import de.oberamsystems.slm.model.AccountingTemplateRepository;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.Contract;
import de.oberamsystems.slm.model.ContractRepository;
import de.oberamsystems.slm.model.Contractor;
import de.oberamsystems.slm.model.ContractorRepository;
import de.oberamsystems.slm.model.Purchase;
import de.oberamsystems.slm.model.PurchaseRepository;
import de.oberamsystems.slm.model.Vendor;
import de.oberamsystems.slm.model.VendorRepository;
import de.oberamsystems.slm.service.AccountingBookService;
import de.oberamsystems.slm.service.AccountingTemplateService;

@Service
public class McpSpendTools {

	@Autowired
	private PurchaseRepository purchaseRepo;

	@Autowired
	private VendorRepository vendorRepo;

	@Autowired
	private ContractRepository contractRepo;

	@Autowired
	private ContractorRepository contractorRepo;

	@Autowired
	private AccountingTemplateRepository accountingTemplateRepo;

	@Autowired
	private AccountingTemplateService accountingTemplateService;

	@Autowired
	private AccountingSplitRepository accountingSplitRepo;

	@Autowired
	private AccountingAccountRepository accountingAccountRepo;

	@Autowired
	private AccountingBookService accountingBookService;

	@Tool(description = "List all registered retail vendors sorted alphabetically by name")
	public List<Map<String, Object>> listVendors() {
		return vendorRepo.findAll().stream()
				.sorted(Comparator.comparing(Vendor::getName, String.CASE_INSENSITIVE_ORDER))
				.map(v -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", v.getId());
					m.put("name", v.getName());
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Create a new retail vendor")
	public Map<String, Object> createVendor(
			@ToolParam(description = "Vendor name (e.g. 'Amazon', 'REWE')") String name) {
		Vendor vendor = vendorRepo.save(new Vendor(null, name.trim()));
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", vendor.getId());
		res.put("name", vendor.getName());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Retrieve recent purchases ordered by most recent date first, optionally filtered by vendorId or search query")
	public List<Map<String, Object>> getPurchases(
			@ToolParam(description = "Optional vendor ID to filter by", required = false) @Nullable Long vendorId,
			@ToolParam(description = "Optional keyword to match in purchase title", required = false) @Nullable String search,
			@ToolParam(description = "Maximum number of purchases to return (default 20)", required = false) @Nullable Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 20;
		String needle = (search != null && !search.isBlank()) ? search.trim().toLowerCase(Locale.ROOT) : null;

		return purchaseRepo.findAll(Sort.by(Sort.Direction.DESC, "purchaseDate")).stream()
				.filter(p -> vendorId == null || (p.getVendor() != null && vendorId.equals(p.getVendor().getId())))
				.filter(p -> needle == null || (p.getTitle() != null && p.getTitle().toLowerCase(Locale.ROOT).contains(needle)))
				.limit(max)
				.map(p -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", p.getId());
					m.put("title", p.getTitle());
					m.put("vendorId", p.getVendor() != null ? p.getVendor().getId() : null);
					m.put("vendorName", p.getVendor() != null ? p.getVendor().getName() : null);
					m.put("price", p.getPrice());
					m.put("purchaseDate", p.getPurchaseDate() != null ? p.getPurchaseDate().toString() : null);
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Log a new purchase with title, vendor (by vendorId or vendorName), price in EUR, and purchase date")
	public Map<String, Object> logPurchase(
			@ToolParam(description = "Title or description of the purchased item") String title,
			@ToolParam(description = "Price in EUR") double price,
			@ToolParam(description = "Vendor ID (use listVendors to look up)", required = false) @Nullable Long vendorId,
			@ToolParam(description = "Vendor name (matched case-insensitively if vendorId is omitted)", required = false) @Nullable String vendorName,
			@ToolParam(description = "Purchase date in format YYYY-MM-DD (optional, defaults to today)", required = false) @Nullable String dateStr) {

		Vendor vendor = resolveVendor(vendorId, vendorName);
		LocalDate date = (dateStr != null && !dateStr.isBlank())
				? LocalDate.parse(dateStr.trim())
				: LocalDate.now(TimeZoneConfig.getZoneId());

		Purchase purchase = new Purchase(null, title.trim(), vendor, (float) price, date);
		purchase = purchaseRepo.save(purchase);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", purchase.getId());
		res.put("title", purchase.getTitle());
		res.put("vendorName", vendor.getName());
		res.put("price", purchase.getPrice());
		res.put("purchaseDate", purchase.getPurchaseDate().toString());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "List all registered outgoing service contractors (telecom, insurance, subscriptions) sorted alphabetically by name")
	public List<Map<String, Object>> listContractors() {
		return contractorRepo.findAll().stream()
				.sorted(Comparator.comparing(Contractor::getName, String.CASE_INSENSITIVE_ORDER))
				.map(c -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", c.getId());
					m.put("name", c.getName());
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Create a new outgoing service contractor (for contracts/subscriptions)")
	public Map<String, Object> createContractor(
			@ToolParam(description = "Contractor name (e.g. 'Telekom', 'Allianz')") String name) {
		Contractor contractor = contractorRepo.save(new Contractor(null, name.trim()));
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", contractor.getId());
		res.put("name", contractor.getName());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "List notable accounting expenses at or above a minimum EUR threshold (default 100 EUR) as shown on /purchases, excluding accounts marked excludeFromPurchases unless includeExcluded is true, ordered by most recent date first")
	public List<Map<String, Object>> listLargeExpenses(
			@ToolParam(description = "Minimum expense amount in EUR (default 100.0)", required = false) @Nullable Double minAmount,
			@ToolParam(description = "Optional fiscal year (e.g. 2026); omit for active fiscal year, or pass 0 for all years", required = false) @Nullable Integer fiscalYear,
			@ToolParam(description = "Maximum number of expenses to return (default 50)", required = false) @Nullable Integer limit,
			@ToolParam(description = "If true, include expenses from accounts excluded from /purchases (default false)", required = false) @Nullable Boolean includeExcluded) {

		BigDecimal threshold = (minAmount != null && minAmount >= 0)
				? BigDecimal.valueOf(minAmount).setScale(2, RoundingMode.HALF_UP)
				: new BigDecimal("100.00");
		int max = (limit != null && limit > 0) ? limit : 50;
		boolean showExcluded = Boolean.TRUE.equals(includeExcluded);

		UUID bookId;
		if (fiscalYear == null) {
			bookId = Objects.requireNonNull(accountingBookService.getOrCreateDefaultBook().getId());
		} else if (fiscalYear <= 0) {
			bookId = null;
		} else {
			AccountingBook book = accountingBookService.resolveBook(fiscalYear);
			bookId = Objects.requireNonNull(book.getId());
		}

		return accountingSplitRepo.findExpenseSplitsAboveThreshold(threshold, bookId, null, showExcluded).stream()
				.limit(max)
				.map(s -> {
					AccountingTransaction tx = Objects.requireNonNull(s.getTransaction());
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("splitId", String.valueOf(s.getId()));
					m.put("transactionId", String.valueOf(tx.getId()));
					m.put("entryDate", tx.getEntryDate().toString());
					m.put("fiscalYear", tx.getBook().getFiscalYear());
					m.put("description", tx.getDescription());
					m.put("memo", s.getMemo());
					m.put("expenseAccount", s.getAccount().getFullName());
					m.put("excludedFromPurchases", s.getAccount().isExcludeFromPurchases());
					m.put("amount", s.getAmount());
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Exclude or re-include an accounting expense account (matched by fullName across all fiscal years) from the /purchases view")
	public Map<String, Object> setAccountExcludedFromPurchases(
			@ToolParam(description = "Full hierarchical account name (e.g. 'Aufwendungen:Sonstiges:Abschreibungen')") String accountFullName,
			@ToolParam(description = "True to exclude from /purchases, false to include") boolean excluded) {

		List<AccountingAccount> matched = accountingAccountRepo.findAllByFullNameIgnoreCase(accountFullName.trim());
		if (matched.isEmpty()) {
			throw new IllegalArgumentException("No accounting account found with fullName: " + accountFullName);
		}
		for (AccountingAccount acc : matched) {
			acc.setExcludeFromPurchases(excluded);
			accountingAccountRepo.save(acc);
		}
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("accountFullName", accountFullName.trim());
		res.put("excluded", excluded);
		res.put("updatedBooksCount", matched.size());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "List contracts and subscriptions with monthly fee, contractor, linked accounting split template, term dates, and calculated lifecycle status")
	public List<Map<String, Object>> listContracts(
			@ToolParam(description = "If true, only return active contracts (default false)", required = false) @Nullable Boolean activeOnly) {

		boolean onlyActive = Boolean.TRUE.equals(activeOnly);
		return contractRepo.findAll(Sort.by(Sort.Direction.DESC, "startDate")).stream()
				.filter(c -> !onlyActive || c.getIsActive())
				.map(c -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", c.getId());
					m.put("title", c.getTitle());
					m.put("contractorId", c.getContractor() != null ? c.getContractor().getId() : null);
					m.put("contractorName", c.getContractor() != null ? c.getContractor().getName() : null);
					m.put("accountingTemplateId", c.getAccountingTemplate() != null ? String.valueOf(c.getAccountingTemplate().getId()) : null);
					m.put("accountingTemplateName", c.getAccountingTemplate() != null ? c.getAccountingTemplate().getName() : null);
					m.put("fee", c.getFee());
					m.put("startDate", c.getStartDate() != null ? c.getStartDate().toString() : null);
					m.put("initialEndDate", c.getInitialEndDate() != null ? c.getInitialEndDate().toString() : null);
					m.put("active", c.getIsActive());
					m.put("autoExtension", c.isAutoExtension());
					m.put("autoExtensionMonths", c.getAutoExtensionMonths());
					m.put("canceled", c.isCanceled());
					m.put("status", c.getCalculatedStatus().name());
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Create a new contract or recurring subscription, optionally linked to an accounting split template")
	public Map<String, Object> createContract(
			@ToolParam(description = "Contract title (e.g. 'Fiber Internet 250')") String title,
			@ToolParam(description = "Recurring fee in EUR") double fee,
			@ToolParam(description = "Start date in format YYYY-MM-DD") String startDateStr,
			@ToolParam(description = "Initial end date in format YYYY-MM-DD") String initialEndDateStr,
			@ToolParam(description = "Contractor ID (use listContractors to look up)", required = false) @Nullable Long contractorId,
			@ToolParam(description = "Contractor name (matched case-insensitively if contractorId is omitted)", required = false) @Nullable String contractorName,
			@ToolParam(description = "Whether the contract auto-extends (default true)", required = false) @Nullable Boolean autoExtension,
			@ToolParam(description = "Auto-extension period in months (default 1)", required = false) @Nullable Integer autoExtensionMonths,
			@ToolParam(description = "Optional UUID of an accounting split template to link (use listAccountingTemplates to look up)", required = false) @Nullable String accountingTemplateId) {

		Contractor contractor = resolveContractor(contractorId, contractorName);
		Contract contract = new Contract();
		contract.setTitle(title.trim());
		contract.setContractor(contractor);
		contract.setFee((float) fee);
		contract.setStartDate(LocalDate.parse(startDateStr.trim()));
		contract.setInitialEndDate(LocalDate.parse(initialEndDateStr.trim()));
		contract.setIsActive(true);
		contract.setAutoExtension(autoExtension == null || autoExtension);
		contract.setAutoExtensionMonths(autoExtensionMonths != null && autoExtensionMonths > 0 ? autoExtensionMonths : 1);
		if (accountingTemplateId != null && !accountingTemplateId.isBlank()) {
			UUID tplId = UUID.fromString(accountingTemplateId.trim());
			AccountingTemplate tpl = accountingTemplateRepo.findById(tplId)
					.orElseThrow(() -> new IllegalArgumentException("Accounting template not found: " + tplId));
			contract.setAccountingTemplate(tpl);
		}
		contract = contractRepo.save(contract);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", contract.getId());
		res.put("title", contract.getTitle());
		res.put("contractorName", contractor.getName());
		res.put("accountingTemplateId", contract.getAccountingTemplate() != null ? String.valueOf(contract.getAccountingTemplate().getId()) : null);
		res.put("accountingTemplateName", contract.getAccountingTemplate() != null ? contract.getAccountingTemplate().getName() : null);
		res.put("fee", contract.getFee());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Book a contract's linked accounting split template immediately in /accounting")
	public Map<String, Object> bookContract(
			@ToolParam(description = "Contract ID (use listContracts to look up)") Long contractId,
			@ToolParam(description = "Optional entry date YYYY-MM-DD (defaults to today)", required = false) @Nullable String dateStr) {

		Contract contract = contractRepo.findById(contractId)
				.orElseThrow(() -> new IllegalArgumentException("Contract not found: " + contractId));
		AccountingTemplate tpl = contract.getAccountingTemplate();
		if (tpl == null || tpl.getId() == null) {
			throw new IllegalStateException("Contract '" + contract.getTitle() + "' is not linked to an accounting split template.");
		}
		LocalDate entryDate = (dateStr != null && !dateStr.isBlank())
				? LocalDate.parse(dateStr.trim())
				: LocalDate.now(TimeZoneConfig.getZoneId());
		BigDecimal totalAmount = tpl.isPercentageBased()
				? BigDecimal.valueOf(contract.getFee()).setScale(2, RoundingMode.HALF_UP)
				: null;
		AccountingTransaction tx = accountingTemplateService.applyTemplate(
				tpl.getId(), null, totalAmount, entryDate, contract.getTitle(), null);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("contractId", contract.getId());
		res.put("transactionId", String.valueOf(tx.getId()));
		res.put("templateName", tpl.getName());
		res.put("entryDate", tx.getEntryDate().toString());
		res.put("status", "SUCCESS");
		return res;
	}

	private Vendor resolveVendor(@Nullable Long vendorId, @Nullable String vendorName) {
		if (vendorId != null) {
			return vendorRepo.findById(vendorId)
					.orElseThrow(() -> new IllegalArgumentException("Vendor not found with ID: " + vendorId));
		}
		if (vendorName != null && !vendorName.isBlank()) {
			String needle = vendorName.trim();
			return vendorRepo.findAll().stream()
					.filter(v -> v.getName().equalsIgnoreCase(needle))
					.findFirst()
					.or(() -> vendorRepo.findAll().stream()
							.filter(v -> v.getName().toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT)))
							.findFirst())
					.orElseThrow(() -> new IllegalArgumentException("Vendor not found with name: " + vendorName));
		}
		throw new IllegalArgumentException("Either vendorId or vendorName must be provided");
	}

	private Contractor resolveContractor(@Nullable Long contractorId, @Nullable String contractorName) {
		if (contractorId != null) {
			return contractorRepo.findById(contractorId)
					.orElseThrow(() -> new IllegalArgumentException("Contractor not found with ID: " + contractorId));
		}
		if (contractorName != null && !contractorName.isBlank()) {
			String needle = contractorName.trim();
			return contractorRepo.findAll().stream()
					.filter(c -> c.getName().equalsIgnoreCase(needle))
					.findFirst()
					.or(() -> contractorRepo.findAll().stream()
							.filter(c -> c.getName().toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT)))
							.findFirst())
					.orElseThrow(() -> new IllegalArgumentException("Contractor not found with name: " + contractorName));
		}
		throw new IllegalArgumentException("Either contractorId or contractorName must be provided");
	}
}
