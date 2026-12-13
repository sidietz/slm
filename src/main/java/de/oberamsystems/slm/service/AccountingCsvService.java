package de.oberamsystems.slm.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.model.AccountType;
import de.oberamsystems.slm.model.AccountingAccount;
import de.oberamsystems.slm.model.AccountingAccountRepository;
import de.oberamsystems.slm.model.AccountingBook;

@Service
public class AccountingCsvService {

	public static final String GERMAN_HEADER =
			"Typ,Volle Kontobezeichnung,Kontobezeichnung,Kontonummer,Beschreibung,Kontofarbe,Bemerkungen,Symbol,Namensraum,Versteckt,Steuerrelevante Information,Platzhalter";

	public record ImportResult(int created, int updated, int totalProcessed) {
	}

	private record ParsedRow(
			AccountType accountType,
			String fullName,
			String name,
			@Nullable String code,
			@Nullable String description,
			@Nullable String color,
			@Nullable String notes,
			String currency,
			String namespace,
			boolean hidden,
			boolean taxRelated,
			boolean placeholder) {
		int depth() {
			int d = 0;
			for (int i = 0; i < fullName.length(); i++) {
				if (fullName.charAt(i) == ':') {
					d++;
				}
			}
			return d;
		}
	}

	private final AccountingAccountRepository accountRepo;
	private final AccountingBookService bookService;

	public AccountingCsvService(
			AccountingAccountRepository accountRepo,
			AccountingBookService bookService) {
		this.accountRepo = accountRepo;
		this.bookService = bookService;
	}

	@Transactional
	public ImportResult importGnuCashAccountsCsv(InputStream inputStream) throws IOException {
		return importGnuCashAccountsCsv(bookService.getOrCreateDefaultBook(), inputStream);
	}

	@Transactional
	public ImportResult importGnuCashAccountsCsv(AccountingBook book, InputStream inputStream) throws IOException {
		bookService.assertOpen(book);
		java.util.UUID bookId = Objects.requireNonNull(book.getId());

		List<ParsedRow> rows = parseGnuCashCsv(inputStream);
		rows.sort(Comparator.comparingInt(ParsedRow::depth)
				.thenComparing(ParsedRow::fullName, String.CASE_INSENSITIVE_ORDER));

		Map<String, AccountingAccount> cacheByLowerFullName = new HashMap<>();
		for (AccountingAccount existing : accountRepo.findByBookIdOrderByFullNameAsc(bookId)) {
			cacheByLowerFullName.put(existing.getFullName().toLowerCase(Locale.ROOT), existing);
		}

		int created = 0;
		int updated = 0;

		for (ParsedRow row : rows) {
			String key = row.fullName().toLowerCase(Locale.ROOT);
			AccountingAccount parent = resolveOrCreateParent(book, row.fullName(), row.accountType(), row.currency(),
					row.namespace(), cacheByLowerFullName);

			AccountingAccount existing = cacheByLowerFullName.get(key);
			AccountingAccount account;
			if (existing != null) {
				account = existing;
				updated++;
			} else {
				account = new AccountingAccount();
				account.setBook(book);
				created++;
			}

			account.setParent(parent);
			account.setAccountType(row.accountType());
			account.setName(row.name());
			account.setFullName(row.fullName());
			account.setCode(row.code());
			account.setDescription(row.description());
			account.setColor(row.color());
			account.setNotes(row.notes());
			account.setCurrency(row.currency());
			account.setNamespace(row.namespace());
			account.setHidden(row.hidden());
			account.setTaxRelated(row.taxRelated());
			account.setPlaceholder(row.placeholder());

			account = accountRepo.save(account);
			cacheByLowerFullName.put(key, account);
		}

		return new ImportResult(created, updated, created + updated);
	}

	@Transactional
	public ImportResult seedGermanStandardChartOfAccounts() throws IOException {
		return seedGermanStandardChartOfAccounts(bookService.getOrCreateDefaultBook());
	}

	@Transactional
	public ImportResult seedGermanStandardChartOfAccounts(AccountingBook book) throws IOException {
		ClassPathResource resource = new ClassPathResource("accounting/GCCA.csv");
		try (InputStream is = resource.getInputStream()) {
			return importGnuCashAccountsCsv(book, is);
		}
	}

	public String exportGnuCashAccountsCsv() {
		return exportGnuCashAccountsCsv(Objects.requireNonNull(bookService.getOrCreateDefaultBook().getId()));
	}

	public String exportGnuCashAccountsCsv(java.util.UUID bookId) {
		List<AccountingAccount> all = accountRepo.findByBookIdOrderByFullNameAsc(bookId);
		Map<java.util.UUID, List<AccountingAccount>> childrenByParent = new HashMap<>();
		List<AccountingAccount> roots = new ArrayList<>();

		for (AccountingAccount a : all) {
			if (a.getParent() == null || a.getParent().getId() == null) {
				roots.add(a);
			} else {
				childrenByParent.computeIfAbsent(a.getParent().getId(), k -> new ArrayList<>()).add(a);
			}
		}

		Comparator<AccountingAccount> siblingOrder = Comparator
				.comparingInt((AccountingAccount a) -> typeOrder(a.getAccountType()))
				.thenComparing(AccountingAccount::getName, String.CASE_INSENSITIVE_ORDER);
		roots.sort(siblingOrder);
		for (List<AccountingAccount> children : childrenByParent.values()) {
			children.sort(Comparator.comparing(AccountingAccount::getName, String.CASE_INSENSITIVE_ORDER));
		}

		StringBuilder sb = new StringBuilder();
		sb.append(GERMAN_HEADER).append("\r\n");
		for (AccountingAccount root : roots) {
			appendAccountRecursive(sb, root, childrenByParent);
		}
		return sb.toString();
	}

	private void appendAccountRecursive(StringBuilder sb, AccountingAccount a,
			Map<java.util.UUID, List<AccountingAccount>> childrenByParent) {
		sb.append(csvField(a.getAccountType().name())).append(',')
				.append(csvField(a.getFullName())).append(',')
				.append(csvField(a.getName())).append(',')
				.append(csvField(a.getCode())).append(',')
				.append(csvField(a.getDescription())).append(',')
				.append(csvField(a.getColor())).append(',')
				.append(csvField(a.getNotes())).append(',')
				.append(csvField(a.getCurrency())).append(',')
				.append(csvField(a.getNamespace())).append(',')
				.append(a.isHidden() ? "T" : "F").append(',')
				.append(a.isTaxRelated() ? "T" : "F").append(',')
				.append(a.isPlaceholder() ? "T" : "F")
				.append("\r\n");

		if (a.getId() != null) {
			List<AccountingAccount> children = childrenByParent.get(a.getId());
			if (children != null) {
				for (AccountingAccount child : children) {
					appendAccountRecursive(sb, child, childrenByParent);
				}
			}
		}
	}

	private @Nullable AccountingAccount resolveOrCreateParent(
			AccountingBook book,
			String fullName,
			AccountType fallbackType,
			String currency,
			String namespace,
			Map<String, AccountingAccount> cache) {
		int lastColon = fullName.lastIndexOf(':');
		if (lastColon <= 0) {
			return null;
		}
		String parentFullName = fullName.substring(0, lastColon);
		String parentKey = parentFullName.toLowerCase(Locale.ROOT);
		AccountingAccount existing = cache.get(parentKey);
		if (existing != null) {
			return existing;
		}
		AccountingAccount grandParent = resolveOrCreateParent(book, parentFullName, fallbackType, currency, namespace, cache);
		int prevColon = parentFullName.lastIndexOf(':');
		String parentShortName = prevColon >= 0 ? parentFullName.substring(prevColon + 1) : parentFullName;

		AccountingAccount created = new AccountingAccount();
		created.setBook(book);
		created.setParent(grandParent);
		created.setAccountType(fallbackType);
		created.setName(parentShortName);
		created.setFullName(parentFullName);
		created.setCurrency(currency);
		created.setNamespace(namespace);
		created.setPlaceholder(true);
		created = accountRepo.save(created);
		cache.put(parentKey, created);
		return created;
	}

	private List<ParsedRow> parseGnuCashCsv(InputStream inputStream) throws IOException {
		List<ParsedRow> rows = new ArrayList<>();
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
			String headerLine = reader.readLine();
			if (headerLine == null) {
				return rows;
			}
			// Strip optional UTF-8 BOM
			if (!headerLine.isEmpty() && headerLine.charAt(0) == '\uFEFF') {
				headerLine = headerLine.substring(1);
			}
			char delimiter = detectDelimiter(headerLine);

			String line;
			while ((line = reader.readLine()) != null) {
				if (line.isBlank()) {
					continue;
				}
				List<String> cols = parseCsvLine(line, delimiter);
				if (cols.size() < 3) {
					continue;
				}
				String typeStr = col(cols, 0);
				String fullName = col(cols, 1);
				String name = col(cols, 2);
				if (typeStr.isEmpty() || fullName.isEmpty()) {
					continue;
				}
				if (name.isEmpty()) {
					int idx = fullName.lastIndexOf(':');
					name = idx >= 0 ? fullName.substring(idx + 1) : fullName;
				}

				AccountType accountType = parseAccountType(typeStr);
				String code = blankToNull(col(cols, 3));
				String description = blankToNull(col(cols, 4));
				String color = blankToNull(col(cols, 5));
				String notes = blankToNull(col(cols, 6));
				String currency = col(cols, 7).isEmpty() ? "EUR" : col(cols, 7);
				String namespace = col(cols, 8).isEmpty() ? "CURRENCY" : col(cols, 8);
				boolean hidden = parseBoolFlag(col(cols, 9));
				boolean taxRelated = parseBoolFlag(col(cols, 10));
				boolean placeholder = parseBoolFlag(col(cols, 11));

				rows.add(new ParsedRow(accountType, fullName, name, code, description, color, notes,
						currency, namespace, hidden, taxRelated, placeholder));
			}
		}
		return rows;
	}

	private static char detectDelimiter(String headerLine) {
		int commas = 0;
		int semicolons = 0;
		for (int i = 0; i < headerLine.length(); i++) {
			char c = headerLine.charAt(i);
			if (c == ',') commas++;
			else if (c == ';') semicolons++;
		}
		return semicolons > commas ? ';' : ',';
	}

	static List<String> parseCsvLine(String line, char delimiter) {
		List<String> fields = new ArrayList<>();
		StringBuilder current = new StringBuilder();
		boolean inQuotes = false;
		for (int i = 0; i < line.length(); i++) {
			char c = line.charAt(i);
			if (inQuotes) {
				if (c == '"') {
					if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
						current.append('"');
						i++;
					} else {
						inQuotes = false;
					}
				} else {
					current.append(c);
				}
			} else {
				if (c == '"') {
					inQuotes = true;
				} else if (c == delimiter) {
					fields.add(current.toString());
					current.setLength(0);
				} else {
					current.append(c);
				}
			}
		}
		fields.add(current.toString());
		return fields;
	}

	private static String csvField(@Nullable String value) {
		if (value == null || value.isEmpty()) {
			return "";
		}
		if (value.indexOf(',') >= 0 || value.indexOf('"') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
			return "\"" + value.replace("\"", "\"\"") + "\"";
		}
		return value;
	}

	private static String col(List<String> cols, int index) {
		return index < cols.size() ? cols.get(index).trim() : "";
	}

	private static @Nullable String blankToNull(String value) {
		return value.isEmpty() ? null : value;
	}

	private static boolean parseBoolFlag(String value) {
		String upper = value.trim().toUpperCase(Locale.ROOT);
		return "T".equals(upper) || "TRUE".equals(upper) || "1".equals(upper) || "Y".equals(upper) || "J".equals(upper);
	}

	private static AccountType parseAccountType(String raw) {
		String normalized = raw.trim().toUpperCase(Locale.ROOT);
		return switch (normalized) {
			case "ASSET", "STOCK", "MUTUAL", "RECEIVABLE" -> AccountType.ASSET;
			case "BANK" -> AccountType.BANK;
			case "CASH" -> AccountType.CASH;
			case "CREDIT" -> AccountType.CREDIT;
			case "LIABILITY", "PAYABLE" -> AccountType.LIABILITY;
			case "INCOME" -> AccountType.INCOME;
			case "EXPENSE" -> AccountType.EXPENSE;
			case "EQUITY", "TRADING" -> AccountType.EQUITY;
			default -> AccountType.valueOf(normalized);
		};
	}

	private static int typeOrder(AccountType type) {
		return switch (type) {
			case ASSET, BANK, CASH -> 1;
			case LIABILITY, CREDIT -> 2;
			case INCOME -> 3;
			case EXPENSE -> 4;
			case EQUITY -> 5;
		};
	}
}
