package de.oberamsystems.slm.controller;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import org.springframework.ui.ConcurrentModel;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

public class SessionControllerTest {

    private SessionController controller;
    private SessionRepository sessionRepo;
    private CodingSessionRepository codingSessionRepo;
    private WorkingSessionRepository workingSessionRepo;
    private FreelanceSessionRepository freelanceSessionRepo;
    private WorkingContractRepository workingContractRepo;
    private de.oberamsystems.slm.service.WorkingContractService workingContractService;
    private LearningSessionRepository learningSessionRepo;
    private GamingSessionRepository gamingSessionRepo;
    private ReadingSessionRepository readingSessionRepo;
    private MeditationSessionRepository meditationSessionRepo;
    private SportSessionRepository sportSessionRepo;
    private SleepSessionRepository sleepSessionRepo;
    private LearningItemRepository learningItemRepo;
    private GameRepository gameRepo;
    private DeviceRepository deviceRepo;
    private BookRepository bookRepo;
    private SportTypeRepository sportTypeRepo;
    private EmployerRepository employerRepo;
    private LectureSessionRepository lectureSessionRepo;
    private CourseRepository courseRepo;

    @BeforeEach
    public void setup() throws Exception {
        controller = new SessionController();

        sessionRepo = mock(SessionRepository.class);
        codingSessionRepo = mock(CodingSessionRepository.class);
        workingSessionRepo = mock(WorkingSessionRepository.class);
        freelanceSessionRepo = mock(FreelanceSessionRepository.class);
        workingContractRepo = mock(WorkingContractRepository.class);
        workingContractService = mock(de.oberamsystems.slm.service.WorkingContractService.class);
        learningSessionRepo = mock(LearningSessionRepository.class);
        gamingSessionRepo = mock(GamingSessionRepository.class);
        readingSessionRepo = mock(ReadingSessionRepository.class);
        meditationSessionRepo = mock(MeditationSessionRepository.class);
        sportSessionRepo = mock(SportSessionRepository.class);
        sleepSessionRepo = mock(SleepSessionRepository.class);
        learningItemRepo = mock(LearningItemRepository.class);
        gameRepo = mock(GameRepository.class);
        deviceRepo = mock(DeviceRepository.class);
        bookRepo = mock(BookRepository.class);
        sportTypeRepo = mock(SportTypeRepository.class);
        employerRepo = mock(EmployerRepository.class);
        lectureSessionRepo = mock(LectureSessionRepository.class);
        courseRepo = mock(CourseRepository.class);

        setField("sessionRepo", sessionRepo);
        setField("codingSessionRepo", codingSessionRepo);
        setField("workingSessionRepo", workingSessionRepo);
        setField("freelanceSessionRepo", freelanceSessionRepo);
        setField("workingContractRepo", workingContractRepo);
        setField("workingContractService", workingContractService);
        when(workingContractService.listActiveContracts()).thenReturn(new ArrayList<>());
        setField("learningSessionRepo", learningSessionRepo);
        setField("gamingSessionRepo", gamingSessionRepo);
        setField("readingSessionRepo", readingSessionRepo);
        setField("meditationSessionRepo", meditationSessionRepo);
        setField("sportSessionRepo", sportSessionRepo);
        setField("sleepSessionRepo", sleepSessionRepo);
        setField("learningItemRepo", learningItemRepo);
        setField("gameRepo", gameRepo);
        setField("deviceRepo", deviceRepo);
        setField("bookRepo", bookRepo);
        setField("sportTypeRepo", sportTypeRepo);
        setField("employerRepo", employerRepo);
        setField("lectureSessionRepo", lectureSessionRepo);
        setField("courseRepo", courseRepo);
    }

    private void setField(String fieldName, Object val) throws Exception {
        java.lang.reflect.Field field = SessionController.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(controller, val);
    }

    @Test
    public void testViewSessionsAll() {
        OffsetDateTime todayStart = LocalDate.now(TimeZoneConfig.getZoneId())
                .atStartOfDay(TimeZoneConfig.getZoneId())
                .toOffsetDateTime();
        List<Session> mockList = new ArrayList<>();
        CodingSession cs = new CodingSession();
        cs.setStart(todayStart.plusHours(10));
        cs.setEnd(todayStart.plusHours(12));
        cs.setBreakDuration(Duration.ofMinutes(15));
        cs.setNetDuration(Duration.ofMinutes(105));
        cs.setFocusRating(5);
        mockList.add(cs);

        WorkingSession ws = new WorkingSession();
        ws.setStart(todayStart.plusHours(8));
        ws.setEnd(todayStart.plusHours(10));
        ws.setBreakDuration(Duration.ofMinutes(30));
        ws.setNetDuration(Duration.ofMinutes(90));
        ws.setFocusRating(4);
        mockList.add(ws);

        when(sessionRepo.findAll()).thenReturn(mockList);

        ConcurrentModel model = new ConcurrentModel();
        String view = controller.viewSessions("ALL", model);

        assertEquals("sessions", view);
        assertEquals("ALL", model.getAttribute("activeType"));
        assertEquals(2, model.getAttribute("totalSessionsCount"));
        assertEquals("3h 15m", model.getAttribute("totalNetDuration"));
        assertEquals("45m", model.getAttribute("totalBreakDuration"));
        assertEquals("4.5", model.getAttribute("avgFocusRating"));
        assertNotNull(model.getAttribute("codingSession"));
        assertNotNull(model.getAttribute("workingSession"));
    }

    @Test
    public void testViewSessionsFilterType() {
        OffsetDateTime todayStart = LocalDate.now(TimeZoneConfig.getZoneId())
                .atStartOfDay(TimeZoneConfig.getZoneId())
                .toOffsetDateTime();
        List<Session> mockList = new ArrayList<>();
        CodingSession cs = new CodingSession();
        cs.setStart(todayStart.plusHours(11));
        cs.setEnd(todayStart.plusHours(12));
        mockList.add(cs);

        WorkingSession ws = new WorkingSession();
        ws.setStart(todayStart.plusHours(9));
        ws.setEnd(todayStart.plusHours(11));
        mockList.add(ws);

        when(sessionRepo.findAll()).thenReturn(mockList);

        ConcurrentModel model = new ConcurrentModel();
        String view = controller.viewSessions("CODING", model);

        assertEquals("sessions", view);
        assertEquals("CODING", model.getAttribute("activeType"));
        assertEquals(1, model.getAttribute("totalSessionsCount"));
    }

    @Test
    public void testCodingSessionsViewAndSubmit() {
        when(codingSessionRepo.findAll()).thenReturn(new ArrayList<>());

        ConcurrentModel model = new ConcurrentModel();
        String view = controller.viewCodingSessions(model);
        assertEquals("coding-sessions", view);
        assertNotNull(model.getAttribute("codingSession"));

        CodingSession cs = new CodingSession();
        cs.setProject("SLM");
        String redirect = controller.submitCodingSessionDirect(cs, 20L);
        assertEquals("redirect:/coding-sessions", redirect);
        assertEquals(Duration.ofMinutes(20), cs.getBreakDuration());
        verify(codingSessionRepo).save(cs);

        CodingSession cs2 = new CodingSession();
        String redirect2 = controller.submitCodingSession(cs2, 10L);
        assertEquals("redirect:/sessions?type=CODING", redirect2);
        assertEquals(Duration.ofMinutes(10), cs2.getBreakDuration());
        verify(codingSessionRepo).save(cs2);
    }

    @Test
    public void testWorkingSessionsViewAndSubmit() {
        when(workingSessionRepo.findAll()).thenReturn(new ArrayList<>());
        when(freelanceSessionRepo.findAll()).thenReturn(new ArrayList<>());
        when(employerRepo.findAll()).thenReturn(new ArrayList<>());
        when(employerRepo.findAll(any(Sort.class))).thenReturn(new ArrayList<>());

        ConcurrentModel model = new ConcurrentModel();
        String view = controller.viewWorkingSessions(model);
        assertEquals("working-sessions", view);
        assertNotNull(model.getAttribute("workingSession"));
        assertNotNull(model.getAttribute("activeContracts"));

        WorkingSession ws = new WorkingSession();
        ws.setProject("Client Project");
        String redirect = controller.submitWorkingSessionDirect(ws, null, 30L);
        assertEquals("redirect:/working-sessions", redirect);
        assertEquals(Duration.ofMinutes(30), ws.getBreakDuration());
        verify(workingSessionRepo).save(ws);

        WorkingSession ws2 = new WorkingSession();
        String redirect2 = controller.submitWorkingSession(ws2, null, 15L);
        assertEquals("redirect:/sessions?type=WORKING", redirect2);
        assertEquals(Duration.ofMinutes(15), ws2.getBreakDuration());
        verify(workingSessionRepo).save(ws2);

        ConcurrentModel fModel = new ConcurrentModel();
        assertEquals("freelance-sessions", controller.viewFreelanceSessions(fModel));
        FreelanceSession fs = new FreelanceSession();
        assertEquals("redirect:/freelance-sessions", controller.submitFreelanceSessionDirect(fs, 10L));
        verify(freelanceSessionRepo).save(fs);
    }

    @Test
    public void testSubmitOtherSessionTypes() {
        // Learning
        LearningSession ls = new LearningSession();
        LearningItem item = new LearningItem();
        item.setId(42L);
        ls.setLearningItem(item);
        when(learningItemRepo.findById(42L)).thenReturn(Optional.of(item));

        String redirectLearn = controller.submitLearningSession(ls, 10L);
        assertEquals("redirect:/sessions?type=LEARNING", redirectLearn);
        assertEquals(Duration.ofMinutes(10), ls.getBreakDuration());
        verify(learningItemRepo).save(item);
        verify(learningSessionRepo).save(ls);

        // Gaming
        GamingSession gs = new GamingSession();
        String redirectGame = controller.submitGamingSession(gs, 15L);
        assertEquals("redirect:/sessions?type=GAMING", redirectGame);
        assertEquals(Duration.ofMinutes(15), gs.getBreakDuration());
        verify(gamingSessionRepo).save(gs);

        // Reading
        ReadingSession rs = new ReadingSession();
        rs.setStart(OffsetDateTime.now().minusHours(2));
        rs.setEnd(OffsetDateTime.now());
        rs.setStartPageCount(10);
        rs.setEndPageCount(70);
        String redirectRead = controller.submitReadingSession(rs, 20L); // 120 - 20 = 100 min, 60 pages -> 36 p/h
        assertEquals("redirect:/sessions?type=READING", redirectRead);
        assertEquals(Duration.ofMinutes(20), rs.getBreakDuration());
        assertEquals(36.0f, rs.getReadingSpeed());
        verify(readingSessionRepo).save(rs);

        // Meditation
        MeditationSession ms = new MeditationSession();
        String redirectMed = controller.submitMeditationSession(ms, 0L);
        assertEquals("redirect:/sessions?type=MEDITATION", redirectMed);
        verify(meditationSessionRepo).save(ms);

        // Sport
        SportSession ss = new SportSession();
        String redirectSport = controller.submitSportSession(ss, 5L);
        assertEquals("redirect:/sessions?type=SPORT", redirectSport);
        assertEquals(Duration.ofMinutes(5), ss.getBreakDuration());
        verify(sportSessionRepo).save(ss);

        // Sleep
        SleepSession sleep = new SleepSession();
        sleep.setStart(OffsetDateTime.now().minusHours(8));
        sleep.setEnd(OffsetDateTime.now());
        org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap redirectAttributes = new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap();
        String redirectSleep = controller.submitSleepSession(sleep, 15L, 90L, 80L, 295L, redirectAttributes);
        assertEquals("redirect:/sessions?type=SLEEP", redirectSleep);
        assertEquals(Duration.ofMinutes(15), sleep.getBreakDuration());
        assertEquals(Duration.ofMinutes(90), sleep.getDeepSleepDuration());
        assertEquals(Duration.ofMinutes(80), sleep.getRemSleepDuration());
        assertEquals(Duration.ofMinutes(295), sleep.getLightSleepDuration());
        verify(sleepSessionRepo).save(sleep);
    }

    @Test
    public void testViewSessionsFourPillarsAndSleep() {
        OffsetDateTime todayStart = LocalDate.now(TimeZoneConfig.getZoneId())
                .atStartOfDay(TimeZoneConfig.getZoneId())
                .toOffsetDateTime();
        List<Session> mockList = new ArrayList<>();

        CodingSession cs = new CodingSession();
        cs.setStart(todayStart.plusHours(10));
        cs.setEnd(todayStart.plusHours(11));
        cs.setNetDuration(Duration.ofMinutes(60));
        mockList.add(cs);

        SportSession ss = new SportSession();
        ss.setStart(todayStart.plusHours(12));
        ss.setEnd(todayStart.plusHours(13));
        ss.setNetDuration(Duration.ofMinutes(45));
        mockList.add(ss);

        SleepSession sl = new SleepSession();
        sl.setStart(todayStart);
        sl.setEnd(todayStart.plusHours(8));
        sl.setNetDuration(Duration.ofHours(8));
        mockList.add(sl);

        GamingSession gs = new GamingSession();
        gs.setStart(todayStart.plusHours(20));
        gs.setEnd(todayStart.plusHours(21));
        gs.setNetDuration(Duration.ofMinutes(60));
        mockList.add(gs);

        when(sessionRepo.findAll()).thenReturn(mockList);

        // Test Category Balances on ALL
        ConcurrentModel modelAll = new ConcurrentModel();
        controller.viewSessions("ALL", modelAll);
        assertEquals("Net Focused Time", modelAll.getAttribute("kpiDurationTitle"));
        assertEquals("1h 00m", modelAll.getAttribute("totalNetDuration"), "Net Focused Time on ALL must exclude Sleep, Sport, and Gaming");
        assertEquals("10h 45m", modelAll.getAttribute("totalLifeTracked"));
        assertEquals("1h 00m", modelAll.getAttribute("productivityDuration"));
        assertEquals("45m", modelAll.getAttribute("sportDuration"));
        assertEquals("8h 00m", modelAll.getAttribute("wellnessDuration"));
        assertEquals("1h 00m", modelAll.getAttribute("leisureDuration"));
        assertNotNull(modelAll.getAttribute("sleepSession"));

        // Test SPORT filter (separate pillar)
        ConcurrentModel modelSport = new ConcurrentModel();
        controller.viewSessions("SPORT", modelSport);
        assertEquals("Active Training Time", modelSport.getAttribute("kpiDurationTitle"));
        assertEquals("45m", modelSport.getAttribute("totalNetDuration"));
        assertEquals(1, modelSport.getAttribute("totalSessionsCount"));

        // Test WELLNESS filter (includes Sleep & Meditation)
        ConcurrentModel modelWellness = new ConcurrentModel();
        controller.viewSessions("WELLNESS", modelWellness);
        assertEquals("Rest & Recovery Time", modelWellness.getAttribute("kpiDurationTitle"));
        assertEquals("8h 00m", modelWellness.getAttribute("totalNetDuration"));
        assertEquals(1, modelWellness.getAttribute("totalSessionsCount"));

        // Test SLEEP specific filter
        ConcurrentModel modelSleep = new ConcurrentModel();
        controller.viewSessions("SLEEP", modelSleep);
        assertEquals("Rest & Recovery Time", modelSleep.getAttribute("kpiDurationTitle"));
        assertEquals("8h 00m", modelSleep.getAttribute("totalNetDuration"));
        assertEquals(1, modelSleep.getAttribute("totalSessionsCount"));

        // Test PRODUCTIVITY filter
        ConcurrentModel modelProd = new ConcurrentModel();
        controller.viewSessions("PRODUCTIVITY", modelProd);
        assertEquals("Net Focused Time", modelProd.getAttribute("kpiDurationTitle"));
        assertEquals("1h 00m", modelProd.getAttribute("totalNetDuration"));
        assertEquals(1, modelProd.getAttribute("totalSessionsCount"));

        // Test LEISURE filter
        ConcurrentModel modelLeisure = new ConcurrentModel();
        controller.viewSessions("LEISURE", modelLeisure);
        assertEquals("Recreation Time", modelLeisure.getAttribute("kpiDurationTitle"));
        assertEquals("1h 00m", modelLeisure.getAttribute("totalNetDuration"));
        assertEquals(1, modelLeisure.getAttribute("totalSessionsCount"));
    }

    @Test
    public void testDeleteSession() {
        UUID id = UUID.fromString("0192e200-0000-7000-8000-000000000001");
        String redirect = controller.deleteSession(id, "CODING");
        assertEquals("redirect:/sessions?type=CODING", redirect);
        verify(sessionRepo).deleteById(id);
    }

    @Test
    public void testViewSessionsBlankModelsHaveDefaultStartTime() {
        when(sessionRepo.findAll()).thenReturn(new ArrayList<>());
        ConcurrentModel model = new ConcurrentModel();
        controller.viewSessions("ALL", model);

        CodingSession cs = (CodingSession) model.getAttribute("codingSession");
        assertNotNull(cs);
        assertNotNull(cs.getStart());
        assertNull(cs.getEnd());
        assertEquals(0, cs.getStart().getSecond());

        WorkingSession ws = (WorkingSession) model.getAttribute("workingSession");
        assertNotNull(ws);
        assertNotNull(ws.getStart());
        assertNull(ws.getEnd());
    }

    @Test
    public void testStopSessionWithExplicitEndTime() {
        UUID id = UUID.fromString("0192e200-0000-7000-8000-000000000005");
        CodingSession session = new CodingSession();
        session.setId(id);
        session.setStatus("IN_PROGRESS");
        session.setStart(OffsetDateTime.now().minusHours(2).truncatedTo(ChronoUnit.MINUTES));
        session.setEnd(null);

        when(sessionRepo.findById(id)).thenReturn(Optional.of(session));

        OffsetDateTime stopTime = OffsetDateTime.now().truncatedTo(ChronoUnit.MINUTES);
        String redirect = controller.stopSession(id, stopTime, 10L, 5, "Completed feature", "Great focus", "CODING");

        assertEquals("redirect:/sessions?type=CODING", redirect);
        assertEquals("COMPLETED", session.getStatus());
        assertEquals(stopTime, session.getEnd());
        assertEquals(Duration.ofMinutes(10), session.getBreakDuration());
        assertEquals(5, session.getFocusRating());
        assertEquals("Completed feature", session.getOutcomeSummary());
        assertEquals("Great focus", session.getComment());
        verify(sessionRepo).save(session);
    }

    @Test
    public void testStopSessionWithNullEndTimeDefaultsToNow() {
        UUID id = UUID.fromString("0192e200-0000-7000-8000-000000000006");
        CodingSession session = new CodingSession();
        session.setId(id);
        session.setStatus("IN_PROGRESS");
        session.setStart(OffsetDateTime.now().minusMinutes(45).truncatedTo(ChronoUnit.MINUTES));
        session.setEnd(null);

        when(sessionRepo.findById(id)).thenReturn(Optional.of(session));

        String redirect = controller.stopSession(id, null, 0L, null, null, null, "ALL");

        assertEquals("redirect:/sessions?type=ALL", redirect);
        assertEquals("COMPLETED", session.getStatus());
        assertNotNull(session.getEnd());
        assertEquals(0, session.getEnd().getSecond());
        verify(sessionRepo).save(session);
    }
}
