package de.oberamsystems.slm;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

@Transactional
public class SessionHubIT extends AbstractIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private SessionRepository sessionRepository;

    @Autowired
    private CodingSessionRepository codingSessionRepository;

    @Autowired
    private WorkingSessionRepository workingSessionRepository;

    @Autowired
    private FreelanceSessionRepository freelanceSessionRepository;

    @Autowired
    private LearningSessionRepository learningSessionRepository;

    @Autowired
    private LearningItemRepository learningItemRepository;

    @Autowired
    private GamingSessionRepository gamingSessionRepository;

    @Autowired
    private GameRepository gameRepository;

    @Autowired
    private PublisherRepository publisherRepository;

    @Autowired
    private StudioRepository studioRepository;

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private ReadingSessionRepository readingSessionRepository;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private AuthorRepository authorRepository;

    @Autowired
    private PressRepository pressRepository;

    @Autowired
    private MeditationSessionRepository meditationSessionRepository;

    @Autowired
    private SportSessionRepository sportSessionRepository;

    @Autowired
    private SportTypeRepository sportTypeRepository;

    @Autowired
    private SleepSessionRepository sleepSessionRepository;

    @Autowired
    private LectureSessionRepository lectureSessionRepository;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private EmployerRepository employerRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        this.mockMvc = webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    private Game createGame(String title) {
        Publisher publisher = new Publisher();
        publisher.setName("Publisher for " + title);
        publisher = publisherRepository.saveAndFlush(publisher);

        Studio studio = new Studio();
        studio.setName("Studio for " + title);
        studio = studioRepository.saveAndFlush(studio);

        Game game = new Game();
        game.setTitle(title);
        game.setPublisher(publisher);
        game.setStudio(studio);
        return gameRepository.saveAndFlush(game);
    }

    @Test
    void testViewSessionsHubAllAndFourPillarsKpis() throws Exception {
        // Anchor within today's local date so all sessions remain inside the WTD window even right after Monday midnight
        OffsetDateTime todayStart = LocalDate.now(TimeZoneConfig.getZoneId())
                .atStartOfDay(TimeZoneConfig.getZoneId())
                .toOffsetDateTime();

        // 1. Productivity: Coding session (1 hour net)
        CodingSession coding = new CodingSession();
        coding.setStart(todayStart.plusHours(9));
        coding.setEnd(todayStart.plusHours(10));
        coding.setBreakDuration(Duration.ZERO);
        coding.setFocusRating(4);
        codingSessionRepository.saveAndFlush(coding);

        // 2. Sport: Sport session (45 minutes)
        SportType sportType = new SportType();
        sportType.setName("Cycling");
        sportType = sportTypeRepository.saveAndFlush(sportType);

        SportSession sport = new SportSession();
        sport.setType(sportType);
        sport.setStart(todayStart.plusHours(11));
        sport.setEnd(todayStart.plusHours(11).plusMinutes(45));
        sport.setBreakDuration(Duration.ZERO);
        sport.setFocusRating(5);
        sportSessionRepository.saveAndFlush(sport);

        // 3. Wellness: Meditation session (30 minutes)
        MeditationSession meditation = new MeditationSession();
        meditation.setStart(todayStart.plusHours(7));
        meditation.setEnd(todayStart.plusHours(7).plusMinutes(30));
        meditation.setBreakDuration(Duration.ZERO);
        meditation.setFocusRating(5);
        meditationSessionRepository.saveAndFlush(meditation);

        // 4. Leisure: Gaming session (90 minutes)
        Game game = createGame("Civilization VI");

        GamingSession gaming = new GamingSession();
        gaming.setGame(game);
        gaming.setStart(todayStart.plusHours(19));
        gaming.setEnd(todayStart.plusHours(20).plusMinutes(30));
        gaming.setBreakDuration(Duration.ZERO);
        gaming.setFocusRating(3);
        gamingSessionRepository.saveAndFlush(gaming);

        // Verify GET /sessions (default ALL)
        // Per ADR 012: On ALL, Net Focused Time strictly aggregates Productivity sessions (1h 00m)
        mockMvc.perform(get("/sessions"))
                .andExpect(status().isOk())
                .andExpect(view().name("sessions"))
                .andExpect(model().attribute("activeType", "ALL"))
                .andExpect(model().attribute("kpiDurationTitle", "Net Focused Time"))
                .andExpect(model().attribute("kpiRatingTitle", "Avg Focus Rating"))
                .andExpect(model().attribute("totalSessionsCount", 4))
                .andExpect(model().attribute("totalNetDuration", "1h 00m"))
                .andExpect(model().attribute("avgFocusRating", "4.0"))
                .andExpect(content().string(containsString("Civilization VI")))
                .andExpect(content().string(containsString("Cycling")));

        // Verify GET /sessions?type=SPORT
        mockMvc.perform(get("/sessions").param("type", "SPORT"))
                .andExpect(status().isOk())
                .andExpect(view().name("sessions"))
                .andExpect(model().attribute("activeType", "SPORT"))
                .andExpect(model().attribute("kpiDurationTitle", "Active Training Time"))
                .andExpect(model().attribute("kpiRatingTitle", "Avg Workout Intensity"))
                .andExpect(model().attribute("totalSessionsCount", 1))
                .andExpect(model().attribute("totalNetDuration", "45m"));

        // Verify GET /sessions?type=WELLNESS
        mockMvc.perform(get("/sessions").param("type", "WELLNESS"))
                .andExpect(status().isOk())
                .andExpect(view().name("sessions"))
                .andExpect(model().attribute("activeType", "WELLNESS"))
                .andExpect(model().attribute("kpiDurationTitle", "Rest & Recovery Time"))
                .andExpect(model().attribute("kpiRatingTitle", "Avg Sleep Quality"))
                .andExpect(model().attribute("totalSessionsCount", 1))
                .andExpect(model().attribute("totalNetDuration", "30m"));

        // Verify GET /sessions?type=LEISURE
        mockMvc.perform(get("/sessions").param("type", "LEISURE"))
                .andExpect(status().isOk())
                .andExpect(view().name("sessions"))
                .andExpect(model().attribute("activeType", "LEISURE"))
                .andExpect(model().attribute("kpiDurationTitle", "Recreation Time"))
                .andExpect(model().attribute("kpiRatingTitle", "Avg Game Rating"))
                .andExpect(model().attribute("totalSessionsCount", 1))
                .andExpect(model().attribute("totalNetDuration", "1h 30m"));

        // Verify GET /sessions?type=MEDITATION
        mockMvc.perform(get("/sessions").param("type", "MEDITATION"))
                .andExpect(status().isOk())
                .andExpect(view().name("sessions"))
                .andExpect(model().attribute("kpiDurationTitle", "Mindfulness Time"))
                .andExpect(model().attribute("kpiRatingTitle", "Avg Mindfulness Rating"));
    }

    @Test
    void testDirectCodingAndWorkingSessionViewsAndSubmissions() throws Exception {
        // Direct coding sessions
        mockMvc.perform(get("/coding-sessions"))
                .andExpect(status().isOk())
                .andExpect(view().name("coding-sessions"))
                .andExpect(model().attributeExists("sessions", "codingSession"));

        mockMvc.perform(post("/coding-sessions")
                        .with(csrf())
                        .param("start", "2026-10-19T10:00")
                        .param("end", "2026-10-19T12:00")
                        .param("breakMinutes", "15")
                        .param("focusRating", "5"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/coding-sessions"));

        assertEquals(1, codingSessionRepository.count());

        // Direct freelance sessions
        Employer employer = new Employer();
        employer.setName("Acme Tech");
        employer = employerRepository.saveAndFlush(employer);

        mockMvc.perform(get("/freelance-sessions"))
                .andExpect(status().isOk())
                .andExpect(view().name("freelance-sessions"))
                .andExpect(model().attributeExists("sessions", "employers", "freelanceSession"));

        mockMvc.perform(post("/freelance-sessions")
                        .with(csrf())
                        .param("start", "2026-10-19T09:00")
                        .param("end", "2026-10-19T17:00")
                        .param("breakMinutes", "60")
                        .param("employer", employer.getId().toString())
                        .param("billable", "true")
                        .param("focusRating", "4"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/freelance-sessions"));

        assertEquals(1, freelanceSessionRepository.count());
    }

    @Test
    void testSubmitAllPolymorphicSessionTypesViaModalEndpoints() throws Exception {
        // 1. POST /sessions/coding
        mockMvc.perform(post("/sessions/coding")
                        .with(csrf())
                        .param("start", "2026-10-19T10:00")
                        .param("end", "2026-10-19T11:30")
                        .param("breakMinutes", "10")
                        .param("focusRating", "4"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sessions?type=CODING"));
        assertEquals(1, codingSessionRepository.count());

        // 2. POST /sessions/freelance
        Employer employer = new Employer();
        employer.setName("Global Inc");
        employer = employerRepository.saveAndFlush(employer);

        mockMvc.perform(post("/sessions/freelance")
                        .with(csrf())
                        .param("start", "2026-10-19T08:00")
                        .param("end", "2026-10-19T16:00")
                        .param("breakMinutes", "45")
                        .param("employer", employer.getId().toString())
                        .param("billable", "false"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sessions?type=FREELANCE"));
        assertEquals(1, freelanceSessionRepository.count());

        // 3. POST /sessions/learning
        LearningItem item = new LearningItem();
        item.setTitle("Distributed Systems Concepts");
        item = learningItemRepository.saveAndFlush(item);

        mockMvc.perform(post("/sessions/learning")
                        .with(csrf())
                        .param("start", "2026-10-19T13:00")
                        .param("end", "2026-10-19T14:00")
                        .param("breakMinutes", "0")
                        .param("learningItem", item.getId().toString())
                        .param("unitsCompleted", "2"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sessions?type=LEARNING"));
        assertEquals(1, learningSessionRepository.count());
        // Verify lastUpdated set
        LearningItem updatedItem = learningItemRepository.findById(item.getId()).orElseThrow();
        assertNotNull(updatedItem.getLastUpdated());

        // 4. POST /sessions/gaming
        Game game = createGame("Elden Ring");

        mockMvc.perform(post("/sessions/gaming")
                        .with(csrf())
                        .param("start", "2026-10-19T20:00")
                        .param("end", "2026-10-19T22:00")
                        .param("breakMinutes", "0")
                        .param("game", game.getId().toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sessions?type=GAMING"));
        assertEquals(1, gamingSessionRepository.count());

        // 5. POST /sessions/reading (tests reading speed calculation)
        Author author = new Author();
        author.setFirstname("Donald");
        author.setLastname("Knuth");
        author = authorRepository.saveAndFlush(author);

        Press press = new Press();
        press.setName("Addison-Wesley");
        press = pressRepository.saveAndFlush(press);

        Book book = new Book();
        book.setIsbn("9780201896831");
        book.setTitle("The Art of Computer Programming");
        book.setAuthor(author);
        book.setPress(press);
        book = bookRepository.saveAndFlush(book);

        // 60 minutes, 30 pages -> readingSpeed = (30 / 60) * 60 = 30 pages/h
        mockMvc.perform(post("/sessions/reading")
                        .with(csrf())
                        .param("start", "2026-10-19T14:00")
                        .param("end", "2026-10-19T15:00")
                        .param("breakMinutes", "0")
                        .param("book", book.getId().toString())
                        .param("startPageCount", "10")
                        .param("endPageCount", "40"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sessions?type=READING"));
        ReadingSession savedReading = readingSessionRepository.findAll().getFirst();
        assertEquals(30.0F, savedReading.getReadingSpeed());

        // 6. POST /sessions/meditation
        mockMvc.perform(post("/sessions/meditation")
                        .with(csrf())
                        .param("start", "2026-10-19T07:00")
                        .param("end", "2026-10-19T07:20")
                        .param("breakMinutes", "0")
                        .param("focusRating", "5"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sessions?type=MEDITATION"));
        assertEquals(1, meditationSessionRepository.count());

        // 7. POST /sessions/sport
        SportType sportType = new SportType();
        sportType.setName("Swimming");
        sportType = sportTypeRepository.saveAndFlush(sportType);

        mockMvc.perform(post("/sessions/sport")
                        .with(csrf())
                        .param("start", "2026-10-19T18:00")
                        .param("end", "2026-10-19T19:00")
                        .param("breakMinutes", "0")
                        .param("type", String.valueOf(sportType.getId())))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sessions?type=SPORT"));
        assertEquals(1, sportSessionRepository.count());

        // 8. POST /sessions/lecture
        Course course = new Course();
        course.setTitle("Distributed Algorithms");
        course = courseRepository.saveAndFlush(course);

        mockMvc.perform(post("/sessions/lecture")
                        .with(csrf())
                        .param("start", "2026-10-19T10:15")
                        .param("end", "2026-10-19T11:45")
                        .param("breakMinutes", "0")
                        .param("courseId", course.getId().toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sessions?type=LECTURE"));
        assertEquals(1, lectureSessionRepository.count());
    }

    @Test
    void testDeleteSession() throws Exception {
        CodingSession coding = new CodingSession();
        coding.setStart(OffsetDateTime.now().minusHours(2));
        coding.setEnd(OffsetDateTime.now().minusHours(1));
        coding.setBreakDuration(Duration.ZERO);
        coding = codingSessionRepository.saveAndFlush(coding);
        UUID sessionId = coding.getId();

        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(post("/sessions/delete/" + sessionId)
                        .with(csrf())
                        .param("returnType", "CODING"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sessions?type=CODING"));

        entityManager.flush();
        entityManager.clear();

        assertFalse(sessionRepository.existsById(sessionId));
    }

    @Test
    void testStartActiveWorkingSessionWithoutEndTime() throws Exception {
        Employer employer = new Employer();
        employer.setName("Acme Corp");
        employer = employerRepository.saveAndFlush(employer);

        mockMvc.perform(post("/sessions/freelance")
                        .with(csrf())
                        .param("project", "Cloud Architecture Migration")
                        .param("start", "2026-10-19T14:00")
                        .param("end", "")
                        .param("employer", String.valueOf(employer.getId()))
                        .param("breakMinutes", "0")
                        .param("billable", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sessions?type=FREELANCE"));

        entityManager.flush();
        entityManager.clear();

        FreelanceSession saved = freelanceSessionRepository.findAll().stream()
                .filter(w -> "Cloud Architecture Migration".equals(w.getProject()))
                .findFirst().orElseThrow();

        assertNotNull(saved.getId());
        assertEquals("IN_PROGRESS", saved.getStatus());
        assertTrue(saved.isInProgress());
        assertNull(saved.getEnd());
        assertNull(saved.getDuration());
        assertNull(saved.getNetDuration());
    }

    @Test
    void testStopActiveWorkingSession() throws Exception {
        FreelanceSession active = new FreelanceSession();
        active.setProject("Autonomous Agent Testing");
        active.setStart(OffsetDateTime.now().minusHours(2));
        active.setEnd(null);
        active.setStatus("IN_PROGRESS");
        active.setBreakDuration(Duration.ZERO);
        active = freelanceSessionRepository.saveAndFlush(active);
        UUID activeId = active.getId();

        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(post("/sessions/" + activeId + "/stop")
                        .with(csrf())
                        .param("end", OffsetDateTime.now().toString())
                        .param("breakMinutes", "15")
                        .param("focusRating", "5")
                        .param("outcomeSummary", "Completed test coverage for active sessions")
                        .param("comment", "Great deep flow state")
                        .param("returnType", "FREELANCE"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sessions?type=FREELANCE"));

        entityManager.flush();
        entityManager.clear();

        Session stopped = sessionRepository.findById(activeId).orElseThrow();
        assertEquals("COMPLETED", stopped.getStatus());
        assertFalse(stopped.isInProgress());
        assertNotNull(stopped.getEnd());
        assertEquals(Duration.ofMinutes(15), stopped.getBreakDuration());
        assertEquals(5, stopped.getFocusRating());
        assertEquals("Completed test coverage for active sessions", stopped.getOutcomeSummary());
        assertEquals("Great deep flow state", stopped.getComment());
        assertNotNull(stopped.getDuration());
        assertNotNull(stopped.getNetDuration());
    }

    @Test
    void testActiveSessionHeroBannerAndRendering() throws Exception {
        CodingSession coding = new CodingSession();
        coding.setProject("SLM v0.0.3-rc2 Feature");
        coding.setStart(OffsetDateTime.now().minusMinutes(45));
        coding.setEnd(null);
        coding.setStatus("IN_PROGRESS");
        codingSessionRepository.saveAndFlush(coding);

        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get("/sessions"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("hasActiveSession", true))
                .andExpect(model().attribute("activeSessions", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(content().string(containsString("Active Session")))
                .andExpect(content().string(containsString("Quick Stop")))
                .andExpect(content().string(containsString("Finish with Review")))
                .andExpect(content().string(containsString("stopSessionModal")));
    }

    @Test
    void testPolymorphicActiveSessionsAcrossSubclasses() throws Exception {
        // 1. Ongoing Meditation
        mockMvc.perform(post("/sessions/meditation")
                        .with(csrf())
                        .param("start", "2026-10-19T06:30")
                        .param("end", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sessions?type=MEDITATION"));

        MeditationSession med = meditationSessionRepository.findAll().stream()
                .filter(m -> m.getEnd() == null)
                .findFirst().orElseThrow();
        assertEquals("IN_PROGRESS", med.getStatus());

        // Stop meditation
        mockMvc.perform(post("/sessions/" + med.getId() + "/stop")
                        .with(csrf())
                        .param("end", "2026-10-19T07:00")
                        .param("focusRating", "4")
                        .param("outcomeSummary", "Mindfulness achieved"))
                .andExpect(status().is3xxRedirection());

        Session stoppedMed = sessionRepository.findById(med.getId()).orElseThrow();
        assertEquals("COMPLETED", stoppedMed.getStatus());
        assertNotNull(stoppedMed.getEnd());

        // 2. Ongoing Sleep Session (going to sleep, wake up unknown)
        mockMvc.perform(post("/sessions/sleep")
                        .with(csrf())
                        .param("start", "2026-10-19T23:00")
                        .param("end", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sessions?type=SLEEP"));

        SleepSession sleep = sleepSessionRepository.findAll().stream()
                .filter(s -> s.getEnd() == null)
                .findFirst().orElseThrow();
        assertEquals("IN_PROGRESS", sleep.getStatus());

        // Wake up & stop sleep session
        mockMvc.perform(post("/sessions/" + sleep.getId() + "/stop")
                        .with(csrf())
                        .param("end", "2026-10-20T07:00")
                        .param("breakMinutes", "10")
                        .param("focusRating", "5"))
                .andExpect(status().is3xxRedirection());

        SleepSession stoppedSleep = sleepSessionRepository.findById(sleep.getId()).orElseThrow();
        assertEquals("COMPLETED", stoppedSleep.getStatus());
        assertNotNull(stoppedSleep.getEnd());
        assertEquals(Duration.ofMinutes(470), stoppedSleep.getLightSleepDuration()); // 480 gross - 10 awake = 470
    }

    @Test
    void testLectureSessionEditModalDataAttributesAndUpdate() throws Exception {
        Course course = new Course();
        course.setTitle("Database Systems");
        course.setCode("CS301");
        course.setSemester("WiSe 2026/27");
        course = courseRepository.saveAndFlush(course);

        LectureSession lecture = new LectureSession(course, 7, "Query Optimization", "Audimax II", LectureActivityType.LAB);
        lecture.setStart(toOffset(2026, 10, 19, 10, 15));
        lecture.setEnd(toOffset(2026, 10, 19, 11, 45));
        lecture.setBreakDuration(Duration.ofMinutes(15));
        lecture.setFocusRating(5);
        lecture.setRecordingUrl("https://stream.university.edu/cs301/07");
        lecture.setSlidesUrl("https://course.university.edu/cs301/slides07.pdf");
        lecture.setComment("B+ tree cost model");
        lecture.setStatus("COMPLETED");
        lecture = lectureSessionRepository.saveAndFlush(lecture);

        // Also persist a non-lecture session to verify polymorphic SpEL short-circuiting on /sessions?type=ALL
        CodingSession coding = new CodingSession();
        coding.setProject("slm");
        coding.setStart(toOffset(2026, 10, 19, 8, 0));
        coding.setEnd(toOffset(2026, 10, 19, 9, 0));
        coding.setBreakDuration(Duration.ZERO);
        coding.setStatus("COMPLETED");
        codingSessionRepository.saveAndFlush(coding);

        entityManager.flush();
        entityManager.clear();

        // 1. Verify GET /sessions?type=ALL renders without SpEL error and defaults to WTD
        mockMvc.perform(get("/sessions").param("type", "ALL"))
                .andExpect(status().isOk())
                .andExpect(view().name("sessions"))
                .andExpect(model().attribute("activeRange", "WTD"));

        // 2. Verify GET /sessions?type=LECTURE&range=TOTAL renders all edit modal data-* attributes properly
        mockMvc.perform(get("/sessions").param("type", "LECTURE").param("range", "TOTAL"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-session-id=\"" + lecture.getId() + "\"")))
                .andExpect(content().string(containsString("data-session-type=\"lecture\"")))
                .andExpect(content().string(containsString("data-start=\"2026-10-19T10:15\"")))
                .andExpect(content().string(containsString("data-end=\"2026-10-19T11:45\"")))
                .andExpect(content().string(containsString("data-break=\"15\"")))
                .andExpect(content().string(containsString("data-focus=\"5\"")))
                .andExpect(content().string(containsString("data-comment=\"B+ tree cost model\"")))
                .andExpect(content().string(containsString("data-course-id=\"" + course.getId() + "\"")))
                .andExpect(content().string(containsString("data-activity-type=\"LAB\"")))
                .andExpect(content().string(containsString("data-lecture-number=\"7\"")))
                .andExpect(content().string(containsString("data-topic=\"Query Optimization\"")))
                .andExpect(content().string(containsString("data-room=\"Audimax II\"")))
                .andExpect(content().string(containsString("data-recording-url=\"https://stream.university.edu/cs301/07\"")))
                .andExpect(content().string(containsString("data-slides-url=\"https://course.university.edu/cs301/slides07.pdf\"")));

        // 3. Verify submitting the edited lecture session updates in place
        mockMvc.perform(post("/sessions/lecture")
                        .with(csrf())
                        .param("id", lecture.getId().toString())
                        .param("courseId", course.getId().toString())
                        .param("activityType", "PRESENTATION")
                        .param("lectureNumber", "8")
                        .param("topic", "Hash Joins & Cost Estimation")
                        .param("room", "Room 2.04")
                        .param("recordingUrl", "https://stream.university.edu/cs301/08")
                        .param("slidesUrl", "https://course.university.edu/cs301/slides08.pdf")
                        .param("start", "2026-10-19T10:30")
                        .param("end", "2026-10-19T12:00")
                        .param("breakMinutes", "10")
                        .param("focusRating", "4")
                        .param("comment", "Updated notes"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sessions?type=LECTURE"));

        entityManager.flush();
        entityManager.clear();

        assertEquals(1, lectureSessionRepository.count());
        LectureSession updated = lectureSessionRepository.findById(lecture.getId()).orElseThrow();
        assertEquals(LectureActivityType.PRESENTATION, updated.getActivityType());
        assertEquals(8, updated.getLectureNumber());
        assertEquals("Hash Joins & Cost Estimation", updated.getTopic());
        assertEquals("Room 2.04", updated.getRoom());
        assertEquals("https://stream.university.edu/cs301/08", updated.getRecordingUrl());
        assertEquals("https://course.university.edu/cs301/slides08.pdf", updated.getSlidesUrl());
        assertEquals(Duration.ofMinutes(10), updated.getBreakDuration());
        assertEquals(4, updated.getFocusRating());
        assertEquals("Updated notes", updated.getComment());
    }

    @Test
    void testAllSessionTypesEditModalDataAttributes() throws Exception {
        // CodingSession
        CodingSession coding = new CodingSession("slm", "github.com/sidietz/slm", "develop", "SLM-42", "Java 27");
        coding.setStart(toOffset(2026, 10, 19, 9, 0));
        coding.setEnd(toOffset(2026, 10, 19, 10, 0));
        coding.setBreakDuration(Duration.ofMinutes(5));
        coding.setStatus("COMPLETED");
        codingSessionRepository.saveAndFlush(coding);

        // FreelanceSession
        Employer emp = new Employer();
        emp.setName("Oberam Systems");
        emp = employerRepository.saveAndFlush(emp);
        FreelanceSession freelance = new FreelanceSession(emp, "Client Portal", false, new java.math.BigDecimal("120.50"), "Architecture");
        freelance.setStart(toOffset(2026, 10, 19, 10, 30));
        freelance.setEnd(toOffset(2026, 10, 19, 12, 0));
        freelance.setBreakDuration(Duration.ZERO);
        freelance.setStatus("COMPLETED");
        freelanceSessionRepository.saveAndFlush(freelance);

        // LearningSession
        LearningItem item = new LearningItem();
        item.setTitle("PostgreSQL Internals");
        item = learningItemRepository.saveAndFlush(item);
        LearningSession learning = new LearningSession(item, 4);
        learning.setStart(toOffset(2026, 10, 19, 13, 0));
        learning.setEnd(toOffset(2026, 10, 19, 14, 0));
        learning.setBreakDuration(Duration.ZERO);
        learning.setStatus("COMPLETED");
        learningSessionRepository.saveAndFlush(learning);

        // GamingSession
        Game game = createGame("Zelda TOTK");
        GamingSession gaming = new GamingSession(game, null, "Story Mode");
        gaming.setStart(toOffset(2026, 10, 19, 20, 0));
        gaming.setEnd(toOffset(2026, 10, 19, 21, 0));
        gaming.setBreakDuration(Duration.ZERO);
        gaming.setStatus("COMPLETED");
        gamingSessionRepository.saveAndFlush(gaming);

        // ReadingSession
        Author author = new Author();
        author.setFirstname("Martin");
        author.setLastname("Kleppmann");
        author.setBirthday(java.time.LocalDate.of(1985, 1, 1));
        author = authorRepository.saveAndFlush(author);
        Press press = new Press();
        press.setName("OReilly");
        press = pressRepository.saveAndFlush(press);
        Book book = new Book();
        book.setIsbn("9781449373320");
        book.setTitle("DDIA");
        book.setAuthor(author);
        book.setPress(press);
        book = bookRepository.saveAndFlush(book);
        ReadingSession reading = new ReadingSession();
        reading.setBook(book);
        reading.setStartPageCount(10);
        reading.setEndPageCount(45);
        reading.setStart(toOffset(2026, 10, 19, 21, 15));
        reading.setEnd(toOffset(2026, 10, 19, 22, 0));
        reading.setBreakDuration(Duration.ZERO);
        reading.setStatus("COMPLETED");
        readingSessionRepository.saveAndFlush(reading);

        // SportSession
        SportType sportType = sportTypeRepository.saveAndFlush(new SportType(null, "Running"));
        SportSession sport = new SportSession(sportType);
        sport.setStart(toOffset(2026, 10, 19, 17, 0));
        sport.setEnd(toOffset(2026, 10, 19, 18, 0));
        sport.setBreakDuration(Duration.ZERO);
        sport.setStatus("COMPLETED");
        sportSessionRepository.saveAndFlush(sport);

        // SleepSession
        SleepSession sleep = new SleepSession();
        sleep.setIsNap(true);
        sleep.setAwakeCount(2);
        sleep.setDeepSleepDuration(Duration.ofMinutes(15));
        sleep.setRemSleepDuration(Duration.ofMinutes(10));
        sleep.setLightSleepDuration(Duration.ofMinutes(20));
        sleep.setStart(toOffset(2026, 10, 19, 14, 30));
        sleep.setEnd(toOffset(2026, 10, 19, 15, 20));
        sleep.setBreakDuration(Duration.ofMinutes(5));
        sleep.setStatus("COMPLETED");
        sleepSessionRepository.saveAndFlush(sleep);

        entityManager.flush();
        entityManager.clear();

        // Verify /sessions?type=ALL&range=TOTAL renders all subtype data-* attributes cleanly without SpEL errors
        mockMvc.perform(get("/sessions").param("type", "ALL").param("range", "TOTAL"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-project=\"slm\"")))
                .andExpect(content().string(containsString("data-repository=\"github.com/sidietz/slm\"")))
                .andExpect(content().string(containsString("data-branch=\"develop\"")))
                .andExpect(content().string(containsString("data-ticket=\"SLM-42\"")))
                .andExpect(content().string(containsString("data-language=\"Java 27\"")))
                .andExpect(content().string(containsString("data-employer-id=\"" + emp.getId() + "\"")))
                .andExpect(content().string(containsString("data-hourly-rate=\"120.50\"")))
                .andExpect(content().string(containsString("data-task-category=\"Architecture\"")))
                .andExpect(content().string(containsString("data-billable=\"false\"")))
                .andExpect(content().string(containsString("data-learning-item-id=\"" + item.getId() + "\"")))
                .andExpect(content().string(containsString("data-units-completed=\"4\"")))
                .andExpect(content().string(containsString("data-game-id=\"" + game.getId() + "\"")))
                .andExpect(content().string(containsString("data-game-mode=\"Story Mode\"")))
                .andExpect(content().string(containsString("data-book-id=\"" + book.getId() + "\"")))
                .andExpect(content().string(containsString("data-start-page=\"10\"")))
                .andExpect(content().string(containsString("data-end-page=\"45\"")))
                .andExpect(content().string(containsString("data-sport-type-id=\"" + sportType.getId() + "\"")))
                .andExpect(content().string(containsString("data-is-nap=\"true\"")))
                .andExpect(content().string(containsString("data-awake-count=\"2\"")))
                .andExpect(content().string(containsString("data-deep-sleep=\"15\"")))
                .andExpect(content().string(containsString("data-rem-sleep=\"10\"")))
                .andExpect(content().string(containsString("data-light-sleep=\"20\"")));

        // Verify /sports also formats data-start and data-end without timezone offset
        mockMvc.perform(get("/sports"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-start=\"2026-10-19T17:00\"")))
                .andExpect(content().string(containsString("data-end=\"2026-10-19T18:00\"")));
    }

    @Test
    void testDurationRangeTabsScopeAllKpisAndFourPillars() throws Exception {
        java.time.ZoneId zone = de.oberamsystems.slm.config.TimeZoneConfig.getZoneId();
        java.time.LocalDate today = java.time.LocalDate.now(zone);
        java.time.LocalDate mondayThisWeek = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
        java.time.LocalDate lastWeekWed = mondayThisWeek.minusDays(5); // Wednesday of last week
        java.time.LocalDate prevYearDate = today.minusYears(1).withMonth(6).withDayOfMonth(15);

        // 1. This week (WTD): 1h 30m gross, 15m break -> 1h 15m net Coding + 30m Sport
        CodingSession wtdCoding = new CodingSession("WTD-Proj", null, null, null, "Java");
        wtdCoding.setStart(mondayThisWeek.atTime(9, 0).atZone(zone).toOffsetDateTime());
        wtdCoding.setEnd(mondayThisWeek.atTime(10, 30).atZone(zone).toOffsetDateTime());
        wtdCoding.setBreakDuration(Duration.ofMinutes(15));
        wtdCoding.setFocusRating(5);
        wtdCoding.setStatus("COMPLETED");
        codingSessionRepository.saveAndFlush(wtdCoding);

        SportType runType = sportTypeRepository.saveAndFlush(new SportType(null, "Trail Run"));
        SportSession wtdSport = new SportSession(runType);
        wtdSport.setStart(mondayThisWeek.atTime(18, 0).atZone(zone).toOffsetDateTime());
        wtdSport.setEnd(mondayThisWeek.atTime(18, 30).atZone(zone).toOffsetDateTime());
        wtdSport.setBreakDuration(Duration.ZERO);
        wtdSport.setStatus("COMPLETED");
        sportSessionRepository.saveAndFlush(wtdSport);

        // 2. Last week (LAST_WEEK): 2h 0m gross, 10m break -> 1h 50m net Coding
        CodingSession lastWeekCoding = new CodingSession("LastWeek-Proj", null, null, null, "Java");
        lastWeekCoding.setStart(lastWeekWed.atTime(10, 0).atZone(zone).toOffsetDateTime());
        lastWeekCoding.setEnd(lastWeekWed.atTime(12, 0).atZone(zone).toOffsetDateTime());
        lastWeekCoding.setBreakDuration(Duration.ofMinutes(10));
        lastWeekCoding.setFocusRating(3);
        lastWeekCoding.setStatus("COMPLETED");
        codingSessionRepository.saveAndFlush(lastWeekCoding);

        // 3. Previous year (only in TOTAL): 3h 0m gross, 0m break -> 3h 0m net Coding
        CodingSession oldCoding = new CodingSession("OldYear-Proj", null, null, null, "Java");
        oldCoding.setStart(prevYearDate.atTime(14, 0).atZone(zone).toOffsetDateTime());
        oldCoding.setEnd(prevYearDate.atTime(17, 0).atZone(zone).toOffsetDateTime());
        oldCoding.setBreakDuration(Duration.ZERO);
        oldCoding.setFocusRating(4);
        oldCoding.setStatus("COMPLETED");
        codingSessionRepository.saveAndFlush(oldCoding);

        entityManager.flush();
        entityManager.clear();

        // WTD: only wtdCoding (1h 15m net, 15m break) + wtdSport (30m)
        mockMvc.perform(get("/sessions").param("type", "ALL").param("range", "WTD"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("activeRange", "WTD"))
                .andExpect(model().attribute("totalSessionsCount", 2))
                .andExpect(model().attribute("totalNetDuration", "1h 15m"))
                .andExpect(model().attribute("totalBreakDuration", "15m"))
                .andExpect(model().attribute("productivityDuration", "1h 15m"))
                .andExpect(model().attribute("sportDuration", "30m"))
                .andExpect(content().string(containsString("Week to Date")))
                .andExpect(content().string(containsString("Last Week")));

        // LAST_WEEK: only lastWeekCoding (1h 50m net, 10m break), 0m sport
        mockMvc.perform(get("/sessions").param("type", "ALL").param("range", "LAST_WEEK"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("activeRange", "LAST_WEEK"))
                .andExpect(model().attribute("totalSessionsCount", 1))
                .andExpect(model().attribute("totalNetDuration", "1h 50m"))
                .andExpect(model().attribute("totalBreakDuration", "10m"))
                .andExpect(model().attribute("productivityDuration", "1h 50m"))
                .andExpect(model().attribute("sportDuration", "0m"));

        // TOTAL: all 4 sessions -> 1h15m + 1h50m + 3h0m = 6h 5m productivity net, 25m breaks, 30m sport
        mockMvc.perform(get("/sessions").param("type", "ALL").param("range", "TOTAL"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("activeRange", "TOTAL"))
                .andExpect(model().attribute("totalSessionsCount", 4))
                .andExpect(model().attribute("totalNetDuration", "6h 05m"))
                .andExpect(model().attribute("totalBreakDuration", "25m"))
                .andExpect(model().attribute("sportDuration", "30m"));
    }
}
