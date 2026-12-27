package de.oberamsystems.slm.service;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.zip.GZIPInputStream;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;
import de.oberamsystems.slm.model.AccountingSplit;
import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.AccountingTransactionRepository;
import de.oberamsystems.slm.model.ReconcileState;

@Service
public class AccountingGnuCashXmlService {

	public record XmlImportResult(int accountsImported, int transactionsImported) {
	}

	private record ParsedAccount(
			String guid,
			@Nullable String parentGuid,
			String name,
			String rawType,
			@Nullable String code,
			@Nullable String description,
			String currency,
			boolean placeholder,
			boolean hidden,
			boolean taxRelated,
			@Nullable String color,
			@Nullable String notes) {
	}

	private final AccountingAccountRepository accountRepo;
	private final AccountingTransactionRepository transactionRepo;
	private final AccountingBookService bookService;

	public AccountingGnuCashXmlService(
			AccountingAccountRepository accountRepo,
			AccountingTransactionRepository transactionRepo,
			AccountingBookService bookService) {
		this.accountRepo = accountRepo;
		this.transactionRepo = transactionRepo;
		this.bookService = bookService;
	}

	@Transactional
	public XmlImportResult importGnuCashXml(InputStream rawInputStream) throws IOException {
		return importGnuCashXml(bookService.getOrCreateDefaultBook(), rawInputStream);
	}

	@Transactional
	public XmlImportResult importGnuCashXml(AccountingBook book, InputStream rawInputStream) throws IOException {
		bookService.assertOpen(book);
		UUID bookId = Objects.requireNonNull(book.getId());
		if (accountRepo.countByBookId(bookId) > 0 || transactionRepo.countByBookId(bookId) > 0) {
			throw new IllegalStateException(
					"GnuCash XML import is only allowed when no accounts or transactions exist yet in fiscal year "
							+ book.getFiscalYear() + ".");
		}

		Document doc = parseDocument(rawInputStream);
		Element bookEl = findBookElement(doc);
		if (bookEl == null) {
			throw new IllegalArgumentException("Invalid GnuCash XML: missing <gnc:book> element.");
		}

		// 1. Collect direct child <gnc:account> elements of <gnc:book> (excludes <gnc:template-transactions>)
		String rootGuid = null;
		Map<String, ParsedAccount> parsedByGuid = new LinkedHashMap<>();
		for (Element accEl : directChildElements(bookEl, "gnc:account")) {
			String guid = directChildText(accEl, "act:id");
			String rawType = directChildText(accEl, "act:type");
			String name = directChildText(accEl, "act:name");
			if (guid == null || rawType == null || name == null) {
				continue;
			}
			if ("ROOT".equalsIgnoreCase(rawType)) {
				rootGuid = guid;
				continue;
			}
			String parentGuid = directChildText(accEl, "act:parent");
			String code = directChildText(accEl, "act:code");
			String description = directChildText(accEl, "act:description");
			String currency = extractCurrency(accEl);
			Map<String, String> slots = extractSlots(directChildElement(accEl, "act:slots"));

			boolean placeholder = "true".equalsIgnoreCase(slots.get("placeholder"));
			boolean hidden = "true".equalsIgnoreCase(slots.get("hidden"));
			boolean taxRelated = "true".equalsIgnoreCase(slots.get("tax-related"));
			String color = blankToNull(slots.get("color"));
			String notes = blankToNull(slots.get("notes"));

			parsedByGuid.put(guid, new ParsedAccount(
					guid,
					parentGuid,
					name.trim(),
					rawType.trim(),
					blankToNull(code),
					blankToNull(description),
					currency,
					placeholder,
					hidden,
					taxRelated,
					color,
					notes));
		}

		// 2. Persist accounts in topological order (parents before children)
		Map<String, AccountingAccount> savedByGuid = new HashMap<>();
		List<ParsedAccount> remaining = new ArrayList<>(parsedByGuid.values());
		int maxPasses = remaining.size() + 2;
		int pass = 0;
		while (!remaining.isEmpty() && pass < maxPasses) {
			pass++;
			List<ParsedAccount> nextRemaining = new ArrayList<>();
			for (ParsedAccount pa : remaining) {
				boolean isTopLevel = pa.parentGuid() == null
						|| pa.parentGuid().equals(rootGuid)
						|| !parsedByGuid.containsKey(pa.parentGuid());
				AccountingAccount parent = null;
				if (!isTopLevel) {
					parent = savedByGuid.get(pa.parentGuid());
					if (parent == null) {
						nextRemaining.add(pa);
						continue;
					}
				}
				AccountingAccount entity = new AccountingAccount();
				entity.setBook(book);
				entity.setParent(parent);
				entity.setAccountType(mapAccountType(pa.rawType()));
				entity.setName(pa.name());
				entity.setFullName(parent == null ? pa.name() : parent.getFullName() + ":" + pa.name());
				entity.setCode(pa.code());
				entity.setDescription(pa.description());
				entity.setCurrency(pa.currency());
				entity.setPlaceholder(pa.placeholder());
				entity.setHidden(pa.hidden());
				entity.setTaxRelated(pa.taxRelated());
				entity.setColor(pa.color());
				entity.setNotes(pa.notes());
				savedByGuid.put(pa.guid(), accountRepo.save(entity));
			}
			remaining = nextRemaining;
		}
		accountRepo.flush();

		// 3. Import direct child <gnc:transaction> elements of <gnc:book> (skips <gnc:template-transactions>)
		int txImported = 0;
		for (Element txEl : directChildElements(bookEl, "gnc:transaction")) {
			LocalDate entryDate = extractTransactionDate(txEl);
			String desc = directChildText(txEl, "trn:description");
			String cleanDesc = (desc == null || desc.isBlank()) ? "(No description)" : desc.trim();
			String num = blankToNull(directChildText(txEl, "trn:num"));
			Map<String, String> txSlots = extractSlots(directChildElement(txEl, "trn:slots"));
			String notes = blankToNull(txSlots.get("notes"));

			Element splitsEl = directChildElement(txEl, "trn:splits");
			if (splitsEl == null) {
				continue;
			}
			List<Element> splitEls = directChildElements(splitsEl, "trn:split");
			if (splitEls.size() < 2) {
				continue;
			}

			AccountingTransaction tx = new AccountingTransaction();
			tx.setBook(book);
			tx.setEntryDate(entryDate);
			tx.setDescription(cleanDesc);
			tx.setNum(num);
			tx.setNotes(notes);

			BigDecimal sum = BigDecimal.ZERO;
			boolean allAccountsFound = true;
			for (Element spEl : splitEls) {
				String accGuid = directChildText(spEl, "split:account");
				AccountingAccount account = accGuid != null ? savedByGuid.get(accGuid) : null;
				if (account == null) {
					allAccountsFound = false;
					break;
				}
				BigDecimal value = parseFraction(directChildText(spEl, "split:value"));
				BigDecimal quantity = parseFraction(directChildText(spEl, "split:quantity"));
				String memo = blankToNull(directChildText(spEl, "split:memo"));
				ReconcileState reconcileState = mapReconcileState(directChildText(spEl, "split:reconciled-state"));

				AccountingSplit split = new AccountingSplit(account, value, memo);
				split.setReconcileState(reconcileState);
				if (quantity.compareTo(value) != 0 && quantity.compareTo(BigDecimal.ZERO) != 0) {
					split.setNativeAmount(quantity);
					BigDecimal rate = value.abs().divide(quantity.abs(), 6, RoundingMode.HALF_UP);
					if (rate.compareTo(BigDecimal.ZERO) > 0) {
						split.setExchangeRate(rate);
					}
				}
				sum = sum.add(value);
				tx.addSplit(split);
			}

			if (!allAccountsFound || tx.getSplits().size() < 2) {
				continue;
			}
			if (sum.compareTo(BigDecimal.ZERO) != 0) {
				throw new IllegalArgumentException(
						"Unbalanced transaction in GnuCash XML on " + entryDate + " ('" + cleanDesc
								+ "'): off by " + sum.toPlainString());
			}
			transactionRepo.save(tx);
			txImported++;
		}

		return new XmlImportResult(savedByGuid.size(), txImported);
	}

	private static Document parseDocument(InputStream raw) throws IOException {
		BufferedInputStream bis = new BufferedInputStream(raw);
		bis.mark(2);
		int b0 = bis.read();
		int b1 = bis.read();
		bis.reset();

		InputStream effective = (b0 == 0x1F && b1 == 0x8B) ? new GZIPInputStream(bis) : bis;

		try {
			DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
			dbf.setNamespaceAware(false);
			dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
			dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
			dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
			dbf.setExpandEntityReferences(false);
			DocumentBuilder db = dbf.newDocumentBuilder();
			return db.parse(effective);
		} catch (ParserConfigurationException | SAXException e) {
			throw new IllegalArgumentException("Failed to parse GnuCash XML file: " + e.getMessage(), e);
		}
	}

	private static @Nullable Element findBookElement(Document doc) {
		NodeList books = doc.getElementsByTagName("gnc:book");
		if (books.getLength() > 0 && books.item(0) instanceof Element el) {
			return el;
		}
		return null;
	}

	private static List<Element> directChildElements(Element parent, String tagName) {
		List<Element> result = new ArrayList<>();
		NodeList children = parent.getChildNodes();
		for (int i = 0; i < children.getLength(); i++) {
			Node n = children.item(i);
			if (n instanceof Element el && tagName.equals(el.getTagName())) {
				result.add(el);
			}
		}
		return result;
	}

	private static @Nullable Element directChildElement(Element parent, String tagName) {
		NodeList children = parent.getChildNodes();
		for (int i = 0; i < children.getLength(); i++) {
			Node n = children.item(i);
			if (n instanceof Element el && tagName.equals(el.getTagName())) {
				return el;
			}
		}
		return null;
	}

	private static @Nullable String directChildText(Element parent, String tagName) {
		Element el = directChildElement(parent, tagName);
		return el != null ? el.getTextContent() : null;
	}

	private static String extractCurrency(Element accEl) {
		Element cmdty = directChildElement(accEl, "act:commodity");
		if (cmdty != null) {
			String id = directChildText(cmdty, "cmdty:id");
			if (id != null && !id.isBlank()) {
				return id.trim().toUpperCase(Locale.ROOT);
			}
		}
		return "EUR";
	}

	private static Map<String, String> extractSlots(@Nullable Element slotsEl) {
		Map<String, String> map = new HashMap<>();
		if (slotsEl == null) {
			return map;
		}
		for (Element slot : directChildElements(slotsEl, "slot")) {
			String key = directChildText(slot, "slot:key");
			Element valEl = directChildElement(slot, "slot:value");
			if (key != null && valEl != null) {
				String gdate = directChildText(valEl, "gdate");
				map.put(key.trim(), gdate != null ? gdate.trim() : valEl.getTextContent().trim());
			}
		}
		return map;
	}

	private static LocalDate extractTransactionDate(Element txEl) {
		Map<String, String> slots = extractSlots(directChildElement(txEl, "trn:slots"));
		String gdate = slots.get("date-posted");
		if (gdate != null && gdate.length() >= 10) {
			return LocalDate.parse(gdate.substring(0, 10));
		}
		Element datePosted = directChildElement(txEl, "trn:date-posted");
		if (datePosted != null) {
			String tsDate = directChildText(datePosted, "ts:date");
			if (tsDate != null && tsDate.length() >= 10) {
				return LocalDate.parse(tsDate.substring(0, 10));
			}
		}
		return LocalDate.now(TimeZoneConfig.getZoneId());
	}

	static BigDecimal parseFraction(@Nullable String raw) {
		if (raw == null || raw.isBlank()) {
			return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
		}
		String s = raw.trim();
		int slash = s.indexOf('/');
		if (slash < 0) {
			return new BigDecimal(s).setScale(2, RoundingMode.HALF_UP);
		}
		BigDecimal num = new BigDecimal(s.substring(0, slash).trim());
		BigDecimal den = new BigDecimal(s.substring(slash + 1).trim());
		if (den.compareTo(BigDecimal.ZERO) == 0) {
			return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
		}
		return num.divide(den, 2, RoundingMode.HALF_UP);
	}

	private static AccountType mapAccountType(String raw) {
		return switch (raw.toUpperCase(Locale.ROOT)) {
			case "BANK" -> AccountType.BANK;
			case "CASH" -> AccountType.CASH;
			case "CREDIT" -> AccountType.CREDIT;
			case "LIABILITY", "PAYABLE" -> AccountType.LIABILITY;
			case "INCOME" -> AccountType.INCOME;
			case "EXPENSE" -> AccountType.EXPENSE;
			case "EQUITY" -> AccountType.EQUITY;
			default -> AccountType.ASSET;
		};
	}

	private static ReconcileState mapReconcileState(@Nullable String raw) {
		if (raw == null) {
			return ReconcileState.NEW;
		}
		return switch (raw.trim().toLowerCase(Locale.ROOT)) {
			case "c" -> ReconcileState.CLEARED;
			case "y" -> ReconcileState.RECONCILED;
			default -> ReconcileState.NEW;
		};
	}

	private static @Nullable String blankToNull(@Nullable String s) {
		return (s == null || s.isBlank()) ? null : s.trim();
	}
}
