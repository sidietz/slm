package de.oberamsystems.slm.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.model.AccountingTransaction;
import de.oberamsystems.slm.model.AccountingTransactionRepository;
import de.oberamsystems.slm.model.Book;
import de.oberamsystems.slm.model.BookRepository;
import de.oberamsystems.slm.model.CalDavEvent;
import de.oberamsystems.slm.model.CalDavEventRepository;
import de.oberamsystems.slm.model.CalDavTask;
import de.oberamsystems.slm.model.CalDavTaskRepository;
import de.oberamsystems.slm.model.Contract;
import de.oberamsystems.slm.model.ContractRepository;
import de.oberamsystems.slm.model.Course;
import de.oberamsystems.slm.model.CourseRepository;
import de.oberamsystems.slm.model.Human;
import de.oberamsystems.slm.model.HumanRepository;
import de.oberamsystems.slm.model.LabReport;
import de.oberamsystems.slm.model.LabReportRepository;
import de.oberamsystems.slm.model.LabResult;
import de.oberamsystems.slm.model.LabResultRepository;
import de.oberamsystems.slm.model.LearningPlan;
import de.oberamsystems.slm.model.LearningPlanRepository;
import de.oberamsystems.slm.model.LearningPlanTopic;
import de.oberamsystems.slm.model.LectureNote;
import de.oberamsystems.slm.model.LectureNoteRepository;
import de.oberamsystems.slm.model.VaultDocument;
import de.oberamsystems.slm.model.VaultDocumentRepository;
import de.oberamsystems.slm.util.CourseComparator;

@Service
public class GlobalSearchService {

	public record SearchHit(
			String title,
			@Nullable String subtitle,
			String url,
			@Nullable String badge) {
	}

	public record SearchGroup(
			String category,
			String icon,
			List<SearchHit> items) {
	}

	public record SearchResponse(
			String query,
			int totalCount,
			List<SearchGroup> groups) {
	}

	private final HumanRepository humanRepo;
	private final CourseRepository courseRepo;
	private final LectureNoteRepository lectureNoteRepo;
	private final LearningPlanRepository learningPlanRepo;
	private final BookRepository bookRepo;
	private final AccountingTransactionRepository accountingTxRepo;
	private final ContractRepository contractRepo;
	private final CalDavEventRepository calDavEventRepo;
	private final CalDavTaskRepository calDavTaskRepo;
	private final VaultDocumentRepository vaultDocumentRepo;
	private final LabReportRepository labReportRepo;
	private final LabResultRepository labResultRepo;

	public GlobalSearchService(
			HumanRepository humanRepo,
			CourseRepository courseRepo,
			LectureNoteRepository lectureNoteRepo,
			LearningPlanRepository learningPlanRepo,
			BookRepository bookRepo,
			AccountingTransactionRepository accountingTxRepo,
			ContractRepository contractRepo,
			CalDavEventRepository calDavEventRepo,
			CalDavTaskRepository calDavTaskRepo,
			VaultDocumentRepository vaultDocumentRepo,
			LabReportRepository labReportRepo,
			LabResultRepository labResultRepo) {
		this.humanRepo = humanRepo;
		this.courseRepo = courseRepo;
		this.lectureNoteRepo = lectureNoteRepo;
		this.learningPlanRepo = learningPlanRepo;
		this.bookRepo = bookRepo;
		this.accountingTxRepo = accountingTxRepo;
		this.contractRepo = contractRepo;
		this.calDavEventRepo = calDavEventRepo;
		this.calDavTaskRepo = calDavTaskRepo;
		this.vaultDocumentRepo = vaultDocumentRepo;
		this.labReportRepo = labReportRepo;
		this.labResultRepo = labResultRepo;
	}

	@Transactional(readOnly = true)
	public SearchResponse search(@Nullable String rawQuery, int limitPerCategory) {
		String query = rawQuery != null ? rawQuery.trim() : "";
		if (query.length() < 2) {
			return new SearchResponse(query, 0, List.of());
		}
		int max = Math.max(1, Math.min(20, limitPerCategory));
		String needle = query.toLowerCase(Locale.ROOT);
		List<SearchGroup> groups = new ArrayList<>();

		// 1. Humans (lastname ASC, firstname ASC)
		List<SearchHit> humanHits = humanRepo.findAll(Sort.by(Sort.Direction.ASC, "lastname", "firstname")).stream()
				.filter(h -> matchesAny(needle, h.getFirstname(), h.getLastname(), h.getFullName(),
						h.getCategory() != null ? h.getCategory().name() : null))
				.limit(max)
				.map(h -> new SearchHit(
						h.getFullName(),
						h.getCategory() != null ? h.getCategory().name() : "Person",
						"/humans",
						"Human"))
				.toList();
		addIfNonEmpty(groups, "People & Contacts", "bi-people", humanHits);

		// 2. University Courses (Semester DESC, Title ASC)
		List<Course> courses = new ArrayList<>(courseRepo.findAll());
		courses.sort(CourseComparator.INSTANCE);
		List<SearchHit> courseHits = courses.stream()
				.filter(c -> matchesAny(needle, c.getTitle(), c.getCode(), c.getSemester(), c.getSyllabus()))
				.limit(max)
				.map(c -> new SearchHit(
						c.getTitle(),
						joinNonBlank(" · ", c.getCode(), c.getSemester()),
						"/courses/" + c.getId(),
						"Course"))
				.toList();
		addIfNonEmpty(groups, "University Courses", "bi-mortarboard", courseHits);

		// 3. Lecture Notes
		List<LectureNote> notes = lectureNoteRepo.searchNotes(query);
		List<SearchHit> noteHits = notes.stream()
				.limit(max)
				.map(n -> new SearchHit(
						n.getTitle(),
						joinNonBlank(" · ",
								n.getCourse() != null ? n.getCourse().getTitle() : null,
								n.getLectureNumber() != null ? ("VL #" + n.getLectureNumber()) : null),
						"/notes/" + n.getId(),
						"Note"))
				.toList();
		addIfNonEmpty(groups, "Lecture Notes", "bi-journal-text", noteHits);

		// 4. Learning Plans & Topics
		List<SearchHit> planHits = new ArrayList<>();
		for (LearningPlan lp : learningPlanRepo.findAllOrderedWithDetails()) {
			if (planHits.size() >= max) {
				break;
			}
			boolean planMatch = matchesAny(needle, lp.getTitle(), lp.getDescription(),
					lp.getCourse() != null ? lp.getCourse().getTitle() : null);
			if (planMatch) {
				planHits.add(new SearchHit(
						lp.getTitle(),
						lp.getProgressPercent() + "% mastered"
								+ (lp.getCourse() != null ? (" · " + lp.getCourse().getTitle()) : ""),
						"/learning-plans/" + lp.getId(),
						"Plan"));
				continue;
			}
			for (LearningPlanTopic topic : lp.getTopics()) {
				if (matchesAny(needle, topic.getTitle(), topic.getDetails())) {
					planHits.add(new SearchHit(
							topic.getTitle(),
							"In plan: " + lp.getTitle(),
							"/learning-plans/" + lp.getId(),
							topic.getStatus().getDisplayName()));
					break;
				}
			}
		}
		addIfNonEmpty(groups, "Learning Plans", "bi-card-checklist", planHits);

		// 5. Books (title ASC)
		List<SearchHit> bookHits = bookRepo.findAll(Sort.by(Sort.Direction.ASC, "title")).stream()
				.filter(b -> matchesAny(needle, b.getTitle(), b.getSeries(), b.getIsbn()))
				.limit(max)
				.map(b -> new SearchHit(
						b.getTitle(),
						joinNonBlank(" · ", b.getSeries(), b.getIsbn()),
						"/books",
						"Book"))
				.toList();
		addIfNonEmpty(groups, "Books", "bi-book", bookHits);

		// 6. Contracts (title ASC)
		List<SearchHit> contractHits = contractRepo.findAll(Sort.by(Sort.Direction.ASC, "title")).stream()
				.filter(c -> matchesAny(needle, c.getTitle(),
						c.getContractor() != null ? c.getContractor().getName() : null))
				.limit(max)
				.map(c -> new SearchHit(
						c.getTitle(),
						c.getContractor() != null ? c.getContractor().getName() : "Contract",
						"/contracts",
						c.getIsActive() ? "Active" : "Inactive"))
				.toList();
		addIfNonEmpty(groups, "Contracts", "bi-file-earmark-check", contractHits);

		// 7. Accounting Transactions (entryDate DESC)
		String encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8);
		List<SearchHit> txHits = accountingTxRepo.findAllByOrderByEntryDateDescCreatedAtDesc().stream()
				.filter(t -> matchesAny(needle, t.getDescription(), t.getNum(), t.getNotes()))
				.limit(max)
				.map(t -> new SearchHit(
						t.getDescription(),
						(t.getEntryDate() != null ? t.getEntryDate().toString() : "")
								+ (t.getNum() != null && !t.getNum().isBlank() ? (" · #" + t.getNum()) : ""),
						"/accounting/transactions?q=" + encodedQuery,
						"Ledger"))
				.toList();
		addIfNonEmpty(groups, "Accounting Ledger", "bi-journal-bookmark", txHits);

		// 8. Nextcloud CalDAV Events & Tasks
		List<SearchHit> calHits = new ArrayList<>();
		List<CalDavTask> tasks = calDavTaskRepo.findAllFromEnabledCalendarsOrdered();
		for (CalDavTask t : tasks) {
			if (calHits.size() >= max) {
				break;
			}
			if (matchesAny(needle, t.getSummary(), t.getDescription())) {
				calHits.add(new SearchHit(
						t.getSummary(),
						"Task · " + t.getCalendar().getDisplayName(),
						"/calendar?tab=TASKS&q=" + encodedQuery,
						t.isCompleted() ? "Done" : "Task"));
			}
		}
		List<CalDavEvent> events = new ArrayList<>(calDavEventRepo.findAll());
		events.sort(Comparator.comparing(CalDavEvent::getStartTime, Comparator.nullsLast(Comparator.reverseOrder())));
		for (CalDavEvent ev : events) {
			if (calHits.size() >= max) {
				break;
			}
			if (matchesAny(needle, ev.getSummary(), ev.getDescription(), ev.getLocation())) {
				calHits.add(new SearchHit(
						ev.getSummary(),
						ev.getCalendar().getDisplayName()
								+ (ev.getStartTime() != null ? (" · " + ev.getStartTime().toLocalDate()) : ""),
						"/calendar?tab=CALENDAR",
						"Event"));
			}
		}
		addIfNonEmpty(groups, "Calendar & Tasks", "bi-calendar3", calHits);

		// 9. Personal Document Vault
		List<SearchHit> docHits = vaultDocumentRepo.findAllByOrderByDocumentDateDescCreatedAtDesc().stream()
				.filter(d -> matchesAny(needle, d.getTitle(), d.getIssuer(), d.getTags(), d.getOriginalFilename(), d.getExtractedText()))
				.limit(max)
				.map(d -> new SearchHit(
						d.getTitle(),
						joinNonBlank(" · ", d.getCategory().getDisplayName(), d.getIssuer(),
								d.getDocumentDate() != null ? d.getDocumentDate().toString() : null),
						"/documents?q=" + encodedQuery,
						"Document"))
				.toList();
		addIfNonEmpty(groups, "Document Vault", "bi-folder2-open", docHits);

		// 10. Health Lab Reports & Drug Levels
		List<SearchHit> labHits = new ArrayList<>();
		for (LabReport rep : labReportRepo.findAllByOrderByReportDateDescCreatedAtDesc()) {
			if (labHits.size() >= max) {
				break;
			}
			if (matchesAny(needle, rep.getTitle(), rep.getLabName(), rep.getNotes())) {
				labHits.add(new SearchHit(
						rep.getTitle(),
						joinNonBlank(" · ", rep.getLabName(), rep.getReportDate().toString()),
						"/health?tab=LABS",
						"Lab Report"));
			}
		}
		for (LabResult res : labResultRepo.findAllByOrderBySampleDateDescAnalyteNameAsc()) {
			if (labHits.size() >= max) {
				break;
			}
			if (matchesAny(needle, res.getAnalyteName(), res.getAnalyteKey(),
					res.getMedication() != null ? res.getMedication().getName() : null)) {
				labHits.add(new SearchHit(
						res.getAnalyteName() + " (" + res.getFormattedValue() + ")",
						res.getSampleDate().toString() + " · " + res.getCategory().getDisplayName(),
						"/health?tab=LABS",
						res.getFlag().getDisplayName()));
			}
		}
		addIfNonEmpty(groups, "Health & Lab Results", "bi-heart-pulse", labHits);

		int total = groups.stream().mapToInt(g -> g.items().size()).sum();
		return new SearchResponse(query, total, groups);
	}

	private static void addIfNonEmpty(List<SearchGroup> groups, String category, String icon, List<SearchHit> hits) {
		if (!hits.isEmpty()) {
			groups.add(new SearchGroup(category, icon, hits));
		}
	}

	private static boolean matchesAny(String needle, @Nullable String... fields) {
		for (String f : fields) {
			if (f != null && f.toLowerCase(Locale.ROOT).contains(needle)) {
				return true;
			}
		}
		return false;
	}

	private static String joinNonBlank(String sep, @Nullable String... parts) {
		StringBuilder sb = new StringBuilder();
		for (String p : parts) {
			if (p != null && !p.isBlank()) {
				if (!sb.isEmpty()) {
					sb.append(sep);
				}
				sb.append(p.trim());
			}
		}
		return sb.toString();
	}
}
