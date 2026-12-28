package pl.tomaszosuch.trainingplatform_backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import pl.tomaszosuch.trainingplatform_backend.dto.response.AthleteOverviewResponse;
import pl.tomaszosuch.trainingplatform_backend.dto.response.CoachOverviewResponse;
import pl.tomaszosuch.trainingplatform_backend.dto.response.TrainingPlanResponse;
import pl.tomaszosuch.trainingplatform_backend.entity.Cooperation;
import pl.tomaszosuch.trainingplatform_backend.entity.TrainingPlan;
import pl.tomaszosuch.trainingplatform_backend.entity.User;
import pl.tomaszosuch.trainingplatform_backend.entity.WorkoutCategory;
import pl.tomaszosuch.trainingplatform_backend.entity.WorkoutLog;
import pl.tomaszosuch.trainingplatform_backend.enums.CooperationStatus;
import pl.tomaszosuch.trainingplatform_backend.enums.Role;
import pl.tomaszosuch.trainingplatform_backend.mapper.TrainingPlanMapperImpl;
import pl.tomaszosuch.trainingplatform_backend.mapper.WorkoutLogMapperImpl;
import pl.tomaszosuch.trainingplatform_backend.repository.CooperationRepository;
import pl.tomaszosuch.trainingplatform_backend.repository.TrainingPlanRepository;
import pl.tomaszosuch.trainingplatform_backend.repository.WorkoutLogRepository;
import pl.tomaszosuch.trainingplatform_backend.service.impl.CoachOverviewServiceImpl;

@ExtendWith(MockitoExtension.class)
@DisplayName("CoachOverviewServiceImplTest")
class CoachOverviewServiceImplTest {

    private static final Long COACH_ID = 1L;
    private static final LocalDate FROM = LocalDate.of(2026, 11, 23);
    private static final LocalDate TO = LocalDate.of(2026, 11, 29);

    @Mock
    private CooperationRepository cooperationRepository;

    @Mock
    private TrainingPlanRepository trainingPlanRepository;

    @Mock
    private WorkoutLogRepository workoutLogRepository;

    private CoachOverviewService service;

    private User coach;
    private WorkoutCategory dance;

    @BeforeEach
    void setUp() {
        service = new CoachOverviewServiceImpl(cooperationRepository, trainingPlanRepository,
                workoutLogRepository, new TrainingPlanMapperImpl(), new WorkoutLogMapperImpl());

        coach = user(COACH_ID, "Jan", "Kowalski", "trener@example.com");
        dance = WorkoutCategory.builder().id(5L).name("Taniec").color("#9B59B6").iconName("music").build();
    }

    private static User user(Long id, String firstName, String lastName, String email) {
        return User.builder()
                .id(id).email(email).firstName(firstName).lastName(lastName)
                .role(Role.USER).isActive(true)
                .build();
    }

    private Cooperation activeWith(User athlete) {
        return Cooperation.builder()
                .coach(coach).athlete(athlete).status(CooperationStatus.ACTIVE)
                .build();
    }

    private void givenAthletes(User... athletes) {
        when(cooperationRepository.findByCoachIdAndStatus(COACH_ID, CooperationStatus.ACTIVE))
                .thenReturn(java.util.Arrays.stream(athletes).map(this::activeWith).toList());
    }

    private TrainingPlan plan(Long id, User owner, LocalDate date, User author) {
        return TrainingPlan.builder()
                .id(id).user(owner).category(dance).title("Plan " + id).plannedDate(date).createdBy(author)
                .build();
    }

    private WorkoutLog log(Long id, User owner, LocalDate date) {
        return WorkoutLog.builder()
                .id(id).user(owner).category(dance).performedDate(date).durationMin(45)
                .build();
    }

    private static List<String> lastNames(CoachOverviewResponse response) {
        return response.athletes().stream().map(AthleteOverviewResponse::lastName).toList();
    }

    @Test
    @DisplayName("bez podopiecznych: pusta lista i ZERO zapytań o plany i wpisy")
    void shouldShortCircuitWithoutAthletes() {
        givenAthletes();

        CoachOverviewResponse response = service.overview(COACH_ID, FROM, TO);

        assertTrue(response.athletes().isEmpty());
        assertEquals(FROM, response.from());
        assertEquals(TO, response.to());
        // Krótka ścieżka: IN () z pustą kolekcją nigdy nie trafia do bazy.
        verifyNoInteractions(trainingPlanRepository, workoutLogRepository);
    }

    @Test
    @DisplayName("konto bez trybu trenera: 200 z pustą listą, nie 403 — flaga nie jest sprawdzana")
    void shouldReturnEmptyListForAccountWithoutCoachMode() {
        givenAthletes();

        CoachOverviewResponse response = service.overview(COACH_ID, FROM, TO);

        assertTrue(response.athletes().isEmpty());
    }

    @Test
    @DisplayName("pyta wyłącznie o współprace ACTIVE")
    void shouldAskOnlyForActiveCooperations() {
        givenAthletes();

        service.overview(COACH_ID, FROM, TO);

        // Stub w givenAthletes jest na ACTIVE; strict stubs Mockito wyłapałyby wywołanie
        // z innym stanem jako niedopasowany argument. verify zostawia to czytelnym wprost.
        verify(cooperationRepository).findByCoachIdAndStatus(COACH_ID, CooperationStatus.ACTIVE);
    }

    @Test
    @DisplayName("kolejność alfabetyczna po polsku — Ł między L a N, Ż na końcu")
    void shouldSortAthletesByPolishAlphabet() {
        // Przy sortowaniu po bajtach (ORDER BY na Alpine) wynik byłby: Lis, Nowak, Łukasik, Żak.
        givenAthletes(
                user(2L, "Ewa", "Żak", "zak@example.com"),
                user(3L, "Ola", "Łukasik", "lukasik@example.com"),
                user(4L, "Anna", "Nowak", "nowak@example.com"),
                user(5L, "Piotr", "Lis", "lis@example.com"));
        when(trainingPlanRepository.findForOverview(anyCollection(), eq(FROM), eq(TO))).thenReturn(List.of());
        when(workoutLogRepository.findForOverview(anyCollection(), eq(FROM), eq(TO))).thenReturn(List.of());

        CoachOverviewResponse response = service.overview(COACH_ID, FROM, TO);

        assertEquals(List.of("Lis", "Łukasik", "Nowak", "Żak"), lastNames(response));
    }

    @Test
    @DisplayName("imiennicy: po imieniu, potem po e-mailu — kolejność stabilna")
    void shouldBreakTiesByFirstNameThenEmail() {
        givenAthletes(
                user(2L, "Anna", "Nowak", "b@example.com"),
                user(3L, "Anna", "Nowak", "a@example.com"),
                user(4L, "Adam", "Nowak", "c@example.com"));
        when(trainingPlanRepository.findForOverview(anyCollection(), eq(FROM), eq(TO))).thenReturn(List.of());
        when(workoutLogRepository.findForOverview(anyCollection(), eq(FROM), eq(TO))).thenReturn(List.of());

        CoachOverviewResponse response = service.overview(COACH_ID, FROM, TO);

        assertEquals(List.of("c@example.com", "a@example.com", "b@example.com"),
                response.athletes().stream().map(AthleteOverviewResponse::email).toList());
    }

    @Test
    @DisplayName("plany i wpisy trafiają do właściwej osoby; osoba bez niczego ma puste tablice")
    void shouldGroupByAthleteAndKeepEmptyRows() {
        User anna = user(2L, "Anna", "Nowak", "anna@example.com");
        User piotr = user(3L, "Piotr", "Wiśniewski", "piotr@example.com");
        givenAthletes(anna, piotr);
        when(trainingPlanRepository.findForOverview(anyCollection(), eq(FROM), eq(TO))).thenReturn(List.of(
                plan(10L, anna, FROM, null),
                plan(11L, anna, TO, null)));
        when(workoutLogRepository.findForOverview(anyCollection(), eq(FROM), eq(TO))).thenReturn(List.of(
                log(20L, anna, FROM)));

        CoachOverviewResponse response = service.overview(COACH_ID, FROM, TO);

        AthleteOverviewResponse annaRow = response.athletes().get(0);
        AthleteOverviewResponse piotrRow = response.athletes().get(1);

        assertEquals(2L, annaRow.athleteId());
        assertEquals(List.of(10L, 11L), annaRow.plans().stream().map(TrainingPlanResponse::id).toList());
        assertEquals(1, annaRow.logs().size());

        assertEquals(3L, piotrRow.athleteId());
        assertTrue(piotrRow.plans().isEmpty());
        assertTrue(piotrRow.logs().isEmpty());
    }

    @Test
    @DisplayName("plany i wpisy pobierane jednym zapytaniem na typ, dla wszystkich podopiecznych naraz")
    @SuppressWarnings("unchecked")
    void shouldQueryAllAthletesAtOnce() {
        User anna = user(2L, "Anna", "Nowak", "anna@example.com");
        User piotr = user(3L, "Piotr", "Wiśniewski", "piotr@example.com");
        User ewa = user(4L, "Ewa", "Zając", "ewa@example.com");
        givenAthletes(anna, piotr, ewa);
        when(trainingPlanRepository.findForOverview(anyCollection(), eq(FROM), eq(TO))).thenReturn(List.of());
        when(workoutLogRepository.findForOverview(anyCollection(), eq(FROM), eq(TO))).thenReturn(List.of());

        service.overview(COACH_ID, FROM, TO);

        ArgumentCaptor<Collection<Long>> planIds = ArgumentCaptor.forClass(Collection.class);
        ArgumentCaptor<Collection<Long>> logIds = ArgumentCaptor.forClass(Collection.class);
        verify(trainingPlanRepository).findForOverview(planIds.capture(), eq(FROM), eq(TO));
        verify(workoutLogRepository).findForOverview(logIds.capture(), eq(FROM), eq(TO));

        assertEquals(Set.of(2L, 3L, 4L), Set.copyOf(planIds.getValue()));
        assertEquals(Set.of(2L, 3L, 4L), Set.copyOf(logIds.getValue()));
    }

    @Test
    @DisplayName("plan w przeglądzie ma pola autorstwa, łącznie z createdById")
    void shouldMapAuthorshipWithTheSameMapper() {
        User anna = user(2L, "Anna", "Nowak", "anna@example.com");
        givenAthletes(anna);
        when(trainingPlanRepository.findForOverview(anyCollection(), eq(FROM), eq(TO)))
                .thenReturn(List.of(plan(10L, anna, FROM, coach)));
        when(workoutLogRepository.findForOverview(anyCollection(), eq(FROM), eq(TO))).thenReturn(List.of());

        TrainingPlanResponse plan = service.overview(COACH_ID, FROM, TO).athletes().getFirst().plans().getFirst();

        assertTrue(plan.createdByCoach());
        assertEquals("Jan Kowalski", plan.createdByName());
        assertEquals(COACH_ID, plan.createdById());
    }

    @Test
    @DisplayName("from późniejsze niż to: 400 przed jakimkolwiek zapytaniem")
    void shouldRejectReversedRange() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.overview(COACH_ID, TO, FROM));

        assertEquals("Data początkowa nie może być późniejsza niż końcowa", ex.getMessage());
        verifyNoInteractions(cooperationRepository, trainingPlanRepository, workoutLogRepository);
    }

    @Test
    @DisplayName("zakres 32 dni: 400 przed jakimkolwiek zapytaniem")
    void shouldRejectRangeLongerThan31Days() {
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = from.plusDays(31);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.overview(COACH_ID, from, to));

        assertEquals("Przegląd obejmuje najwyżej 31 dni — wybierz krótszy zakres", ex.getMessage());
        verifyNoInteractions(cooperationRepository, trainingPlanRepository, workoutLogRepository);
    }

    @Test
    @DisplayName("zakres dokładnie 31 dni i zakres jednodniowy przechodzą")
    void shouldAcceptBoundaryRanges() {
        givenAthletes();

        LocalDate december1 = LocalDate.of(2026, 12, 1);
        LocalDate december31 = LocalDate.of(2026, 12, 31);

        assertEquals(december31, service.overview(COACH_ID, december1, december31).to());
        assertEquals(december1, service.overview(COACH_ID, december1, december1).to());
    }

}