package de.oberamsystems.slm.mcp;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.converter.StringToOffsetDateTimeConverter;
import de.oberamsystems.slm.model.Author;
import de.oberamsystems.slm.model.AuthorRepository;
import de.oberamsystems.slm.model.Book;
import de.oberamsystems.slm.model.BookGenreEnum;
import de.oberamsystems.slm.model.BookRepository;
import de.oberamsystems.slm.model.BookTypeEnum;
import de.oberamsystems.slm.model.Press;
import de.oberamsystems.slm.model.PressRepository;
import de.oberamsystems.slm.model.ReadingSession;
import de.oberamsystems.slm.model.ReadingSessionRepository;

@Service
public class McpBookTools {

	@Autowired
	private BookRepository bookRepo;

	@Autowired
	private AuthorRepository authorRepo;

	@Autowired
	private PressRepository pressRepo;

	@Autowired
	private ReadingSessionRepository readingSessionRepo;

	@Tool(description = "List all registered authors sorted alphabetically by last name then first name")
	public List<Map<String, Object>> listAuthors() {
		return authorRepo.findAll().stream()
				.sorted(Comparator.comparing(Author::getLastname, String.CASE_INSENSITIVE_ORDER)
						.thenComparing(Author::getFirstname, String.CASE_INSENSITIVE_ORDER))
				.map(a -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", a.getId());
					m.put("firstname", a.getFirstname());
					m.put("lastname", a.getLastname());
					m.put("birthday", a.getBirthday() != null ? a.getBirthday().toString() : null);
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "List all registered book publishers/presses sorted alphabetically by name")
	public List<Map<String, Object>> listPresses() {
		return pressRepo.findAll().stream()
				.sorted(Comparator.comparing(Press::getName, String.CASE_INSENSITIVE_ORDER))
				.map(p -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", p.getId());
					m.put("name", p.getName());
					m.put("hq", p.getHq());
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "List or search books in the personal library sorted alphabetically by title")
	public List<Map<String, Object>> listBooks(
			@ToolParam(description = "Optional search keyword matching book title, series, or ISBN", required = false) @Nullable String search,
			@ToolParam(description = "Optional book type filter: FICTION or NONFICTION", required = false) @Nullable String bookType) {

		String needle = (search != null && !search.isBlank()) ? search.trim().toLowerCase(Locale.ROOT) : null;
		BookTypeEnum typeFilter = (bookType != null && !bookType.isBlank())
				? BookTypeEnum.valueOf(bookType.trim().toUpperCase(Locale.ROOT))
				: null;

		return bookRepo.findAll().stream()
				.sorted(Comparator.comparing(Book::getTitle, String.CASE_INSENSITIVE_ORDER))
				.filter(b -> typeFilter == null || typeFilter == b.getBookType())
				.filter(b -> needle == null
						|| b.getTitle().toLowerCase(Locale.ROOT).contains(needle)
						|| (b.getSeries() != null && b.getSeries().toLowerCase(Locale.ROOT).contains(needle))
						|| b.getIsbn().toLowerCase(Locale.ROOT).contains(needle))
				.map(b -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", b.getId());
					m.put("isbn", b.getIsbn());
					m.put("title", b.getTitle());
					m.put("series", b.getSeries());
					m.put("pageCount", b.getPageCount());
					m.put("price", b.getPrice());
					m.put("bookType", b.getBookType() != null ? b.getBookType().name() : null);
					m.put("bookGenre", b.getBookGenre() != null ? b.getBookGenre().name() : null);
					m.put("author", b.getAuthor() != null
							? (b.getAuthor().getFirstname() + " " + b.getAuthor().getLastname()).trim()
							: null);
					m.put("press", b.getPress() != null ? b.getPress().getName() : null);
					m.put("lastRead", b.getLastRead() != null ? b.getLastRead().toString() : null);
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Add a new book to the personal library")
	public Map<String, Object> addBook(
			@ToolParam(description = "10- or 13-character ISBN (unique)") String isbn,
			@ToolParam(description = "Book title") String title,
			@ToolParam(description = "Total page count") int pageCount,
			@ToolParam(description = "Optional purchase price in EUR (default 0)", required = false) @Nullable Double price,
			@ToolParam(description = "Optional series name", required = false) @Nullable String series,
			@ToolParam(description = "Author ID (required; use listAuthors to look up)") Long authorId,
			@ToolParam(description = "Press/publisher ID (required; use listPresses to look up)") Long pressId,
			@ToolParam(description = "Optional book type: FICTION or NONFICTION", required = false) @Nullable String bookType,
			@ToolParam(description = "Optional genre: ACTION, BIOGRAPHY, CHILDREN, CRIME, ESSAY, FANTASY, FOODDRINK, GRAPHICNOVEL, GUIDE, HISTORICALFICTION, HISTORY, HORROR, HUMANITIES, HUMOR, NEWADULT, PARENTING, PHILOSOPHICFICTION, PHOTOGRAPHY, RELIGION, ROMANCE, SCIENCE, SCIFI, SELFHELP, SHORTSTORY, THRILLER, TRAVEL, TRUECRIME, YOUNGADULT", required = false) @Nullable String bookGenre,
			@ToolParam(description = "Optional buy date in format YYYY-MM-DD", required = false) @Nullable String buyDateStr) {

		Book book = new Book();
		book.setIsbn(isbn.trim());
		book.setTitle(title.trim());
		book.setPageCount(pageCount);
		book.setPrice(price != null ? price.floatValue() : 0f);
		book.setSeries(series);
		if (authorId != null) {
			Author author = authorRepo.findById(authorId)
					.orElseThrow(() -> new IllegalArgumentException("Author not found with ID: " + authorId));
			book.setAuthor(author);
		}
		if (pressId != null) {
			Press press = pressRepo.findById(pressId)
					.orElseThrow(() -> new IllegalArgumentException("Press not found with ID: " + pressId));
			book.setPress(press);
		}
		if (bookType != null && !bookType.isBlank()) {
			book.setBookType(BookTypeEnum.valueOf(bookType.trim().toUpperCase(Locale.ROOT)));
		}
		if (bookGenre != null && !bookGenre.isBlank()) {
			book.setBookGenre(BookGenreEnum.valueOf(bookGenre.trim().toUpperCase(Locale.ROOT)));
		}
		if (buyDateStr != null && !buyDateStr.isBlank()) {
			book.setBuyDate(LocalDate.parse(buyDateStr.trim()));
		}

		book = bookRepo.save(book);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", book.getId());
		res.put("isbn", book.getIsbn());
		res.put("title", book.getTitle());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "Log a completed reading session for a book (Productivity pillar)")
	public Map<String, Object> logReadingSession(
			@ToolParam(description = "Start time in format YYYY-MM-DDTHH:mm") String startStr,
			@ToolParam(description = "End time in format YYYY-MM-DDTHH:mm") String endStr,
			@ToolParam(description = "Book ID (use listBooks to look up)", required = false) @Nullable Long bookId,
			@ToolParam(description = "Book title (matched case-insensitively if bookId is omitted)", required = false) @Nullable String bookTitle,
			@ToolParam(description = "Starting page number", required = false) @Nullable Integer startPage,
			@ToolParam(description = "Ending page number", required = false) @Nullable Integer endPage,
			@ToolParam(description = "Break duration in minutes (default 0)", required = false) @Nullable Integer breakMinutes,
			@ToolParam(description = "Focus rating from 1 to 5", required = false) @Nullable Integer focusRating,
			@ToolParam(description = "Outcome summary / key takeaways", required = false) @Nullable String outcome,
			@ToolParam(description = "Notes or reflection comment", required = false) @Nullable String comment) {

		OffsetDateTime start = StringToOffsetDateTimeConverter.parse(startStr);
		OffsetDateTime end = StringToOffsetDateTimeConverter.parse(endStr);
		if (start == null || end == null) {
			throw new IllegalArgumentException("Invalid start or end datetime: " + startStr + ", " + endStr);
		}
		int bMinutes = (breakMinutes != null && breakMinutes >= 0) ? breakMinutes : 0;
		Book book = resolveBook(bookId, bookTitle);

		ReadingSession rs = new ReadingSession();
		if (book != null) {
			rs.setBook(book);
		}
		int sp = startPage != null ? startPage : 0;
		int ep = endPage != null ? endPage : sp;
		rs.setStartPageCount(sp);
		rs.setEndPageCount(ep);

		long netMinutes = Math.max(1L, Duration.between(start, end).toMinutes() - bMinutes);
		int pagesRead = Math.max(0, ep - sp);
		rs.setReadingSpeed(pagesRead > 0 ? (pagesRead * 60f) / netMinutes : 0f);

		rs.setStart(start);
		rs.setEnd(end);
		rs.setBreakDuration(Duration.ofMinutes(bMinutes));
		rs.setFocusRating(focusRating);
		rs.setOutcomeSummary(outcome);
		rs.setComment(comment);
		rs.setStatus("COMPLETED");
		rs = readingSessionRepo.save(rs);

		if (book != null) {
			book.setLastRead(end.toLocalDate());
			bookRepo.save(book);
		}

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", String.valueOf(rs.getId()));
		res.put("book", book != null ? book.getTitle() : null);
		res.put("pagesRead", pagesRead);
		res.put("readingSpeedPagesPerHour", rs.getReadingSpeed());
		res.put("start", rs.getStart().toString());
		res.put("end", rs.getEnd() != null ? rs.getEnd().toString() : null);
		res.put("status", "SUCCESS");
		return res;
	}

	private @Nullable Book resolveBook(@Nullable Long bookId, @Nullable String bookTitle) {
		if (bookId != null) {
			return bookRepo.findById(bookId)
					.orElseThrow(() -> new IllegalArgumentException("Book not found with ID: " + bookId));
		}
		if (bookTitle != null && !bookTitle.isBlank()) {
			String needle = bookTitle.trim();
			return bookRepo.findAll().stream()
					.filter(b -> b.getTitle().equalsIgnoreCase(needle))
					.findFirst()
					.or(() -> bookRepo.findAll().stream()
							.filter(b -> b.getTitle().toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT)))
							.findFirst())
					.orElseThrow(() -> new IllegalArgumentException("Book not found with title: " + bookTitle));
		}
		return null;
	}
}
