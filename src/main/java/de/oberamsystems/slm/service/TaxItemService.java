package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingSplitRepository;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.TaxAnlageCode;
import de.oberamsystems.slm.model.TaxDocument;
import de.oberamsystems.slm.model.TaxDocumentRepository;
import de.oberamsystems.slm.model.TaxItem;
import de.oberamsystems.slm.model.TaxItemDirection;
import de.oberamsystems.slm.model.TaxItemRepository;
import de.oberamsystems.slm.util.TaxCategoryCatalog;
import de.oberamsystems.slm.util.TaxCategoryCatalog.TaxSubcategory;

@Service
public class TaxItemService {

	private final TaxItemRepository taxItemRepo;
	private final TaxDocumentRepository taxDocumentRepo;
	private final AccountingSplitRepository splitRepo;

	public TaxItemService(
			TaxItemRepository taxItemRepo,
			TaxDocumentRepository taxDocumentRepo,
			AccountingSplitRepository splitRepo) {
		this.taxItemRepo = taxItemRepo;
		this.taxDocumentRepo = taxDocumentRepo;
		this.splitRepo = splitRepo;
	}

	public List<Integer> listAvailableYears() {
		Set<Integer> years = new LinkedHashSet<>();
		int currentYear = LocalDate.now(TimeZoneConfig.getZoneId()).getYear();
		years.add(currentYear);
		years.addAll(taxItemRepo.findDistinctTaxYears());
		List<Integer> sorted = new ArrayList<>(years);
		sorted.sort(Comparator.reverseOrder());
		return sorted;
	}

	public List<TaxItem> listItems(int taxYear, @Nullable TaxItemDirection direction) {
		return listItems(taxYear, direction, false);
	}

	public List<TaxItem> listItems(int taxYear, @Nullable TaxItemDirection direction, boolean uncategorizedOnly) {
		List<TaxItem> items = direction == null
				? taxItemRepo.findByTaxYearOrderByEntryDateDesc(taxYear)
				: taxItemRepo.findByTaxYearAndDirectionOrderByEntryDateDesc(taxYear, direction);
		if (!uncategorizedOnly) {
			return items;
		}
		return items.stream().filter(TaxItem::isUncategorized).toList();
	}

	public Map<UUID, TaxDocument> findDocumentsByTaxItemIds(List<UUID> itemIds) {
		Map<UUID, TaxDocument> map = new LinkedHashMap<>();
		if (itemIds.isEmpty()) {
			return map;
		}
		for (TaxDocument doc : taxDocumentRepo.findByTaxItemIdIn(itemIds)) {
			if (doc.getTaxItem() != null && doc.getTaxItem().getId() != null) {
				map.put(doc.getTaxItem().getId(), doc);
			}
		}
		return map;
	}

	@Transactional
	public Optional<TaxItem> setSplitTaxRelevant(UUID splitId, boolean taxRelevant) {
		AccountingSplit split = splitRepo.findById(splitId)
				.orElseThrow(() -> new IllegalArgumentException("Accounting split not found: " + splitId));
		split.setTaxRelevant(taxRelevant);
		splitRepo.saveAndFlush(split);

		if (taxRelevant) {
			return Optional.of(syncFromSplit(split));
		} else {
			taxItemRepo.findByAccountingSplitId(splitId).ifPresent(taxItemRepo::delete);
			return Optional.empty();
		}
	}

	@Transactional
	public TaxItem syncFromSplit(AccountingSplit split) {
		UUID splitId = split.getId();
		if (splitId == null) {
			throw new IllegalArgumentException("Accounting split must be persisted before syncing tax item.");
		}
		Optional<TaxItem> existingOpt = taxItemRepo.findByAccountingSplitId(splitId);
		TaxItem item = existingOpt.orElseGet(TaxItem::new);

		AccountingTransaction tx = split.getTransaction();
		LocalDate entryDate = tx != null ? tx.getEntryDate() : LocalDate.now(TimeZoneConfig.getZoneId());
		AccountingAccount acc = split.getAccount();
		TaxItemDirection dir = inferDirection(acc, split.getAmount());

		String desc = (tx != null && tx.getDescription() != null && !tx.getDescription().isBlank())
				? tx.getDescription()
				: acc.getName();
		if (split.getMemo() != null && !split.getMemo().isBlank() && !desc.contains(split.getMemo())) {
			desc = desc + " — " + split.getMemo();
		}

		item.setAccountingSplit(split);
		item.setTaxYear(entryDate.getYear());
		item.setEntryDate(entryDate);
		item.setDirection(dir);
		item.setAmount(split.getAmount().abs());
		item.setDescription(desc);
		if (existingOpt.isEmpty()) {
			item.setDeductiblePct(new BigDecimal("100.00"));
			item.setAnlageCode(TaxAnlageCode.UNASSIGNED.name());
			item.setCategoryCode("UNCATEGORIZED");
			item.setSubcategoryCode("OTHER");
		}
		return taxItemRepo.saveAndFlush(item);
	}

	@Transactional
	public TaxItem createManualItem(
			TaxItemDirection direction,
			LocalDate entryDate,
			BigDecimal amount,
			@Nullable BigDecimal deductiblePct,
			String subcategoryCode,
			String description,
			@Nullable String notes) {
		if (amount.compareTo(BigDecimal.ZERO) < 0) {
			throw new IllegalArgumentException("Amount must not be negative.");
		}
		if (description == null || description.isBlank()) {
			throw new IllegalArgumentException("Description is required.");
		}
		TaxItem item = new TaxItem();
		item.setTaxYear(entryDate.getYear());
		item.setDirection(direction);
		item.setEntryDate(entryDate);
		item.setAmount(amount);
		item.setDeductiblePct(deductiblePct != null ? deductiblePct : new BigDecimal("100.00"));
		item.setDescription(description.trim());
		item.setNotes(notes);
		applySubcategory(item, subcategoryCode);
		return taxItemRepo.saveAndFlush(item);
	}

	@Transactional
	public TaxItem categorizeItem(
			UUID taxItemId,
			String subcategoryCode,
			@Nullable BigDecimal deductiblePct,
			@Nullable String notes) {
		TaxItem item = taxItemRepo.findById(taxItemId)
				.orElseThrow(() -> new IllegalArgumentException("Tax item not found: " + taxItemId));
		applySubcategory(item, subcategoryCode);
		if (deductiblePct != null) {
			item.setDeductiblePct(deductiblePct);
		}
		if (notes != null) {
			item.setNotes(notes);
		}
		return taxItemRepo.saveAndFlush(item);
	}

	@Transactional
	public void deleteManualOrUnlinkItem(UUID taxItemId) {
		TaxItem item = taxItemRepo.findById(taxItemId)
				.orElseThrow(() -> new IllegalArgumentException("Tax item not found: " + taxItemId));
		if (item.getAccountingSplit() != null) {
			AccountingSplit split = item.getAccountingSplit();
			split.setTaxRelevant(false);
			splitRepo.saveAndFlush(split);
		}
		taxItemRepo.delete(item);
	}

	private void applySubcategory(TaxItem item, String subcategoryCode) {
		Optional<TaxSubcategory> subOpt = TaxCategoryCatalog.findSubcategory(subcategoryCode);
		if (subOpt.isPresent()) {
			TaxSubcategory sub = subOpt.get();
			item.setDirection(sub.direction());
			item.setAnlageCode(sub.anlage().name());
			item.setCategoryCode(sub.categoryCode());
			item.setSubcategoryCode(sub.code());
		} else {
			item.setAnlageCode(TaxAnlageCode.UNASSIGNED.name());
			item.setCategoryCode("UNCATEGORIZED");
			item.setSubcategoryCode("OTHER");
		}
	}

	private TaxItemDirection inferDirection(AccountingAccount acc, BigDecimal signedAmount) {
		if (acc.getAccountType() == AccountType.INCOME) {
			return TaxItemDirection.INCOME;
		}
		if (acc.getAccountType() == AccountType.EXPENSE) {
			return TaxItemDirection.EXPENSE;
		}
		return signedAmount.signum() < 0 ? TaxItemDirection.INCOME : TaxItemDirection.EXPENSE;
	}
}
