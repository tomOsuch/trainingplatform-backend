package pl.tomaszosuch.trainingplatform_backend.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import pl.tomaszosuch.trainingplatform_backend.entity.TrainingPlan;
import pl.tomaszosuch.trainingplatform_backend.entity.User;
import pl.tomaszosuch.trainingplatform_backend.entity.WorkoutCategory;
import pl.tomaszosuch.trainingplatform_backend.entity.WorkoutLog;
import pl.tomaszosuch.trainingplatform_backend.enums.Role;
import pl.tomaszosuch.trainingplatform_backend.support.PostgresContainerSupport;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@DisplayName("CoachOverviewQueryTest")
class CoachOverviewQueryTest extends PostgresContainerSupport {

    private static final LocalDate FROM = LocalDate.of(2026, 11, 23);
    private static final LocalDate TO = LocalDate.of(2026, 11, 29);
    private static final LocalDate MID = LocalDate.of(2026, 11, 25);

    @Autowired
    private TestEntityManager em;

    @Autowired
    private TrainingPlanRepository trainingPlanRepository;

    @Autowired
    private WorkoutLogRepository workoutLogRepository;

    private User coach;
    private User anna;
    private User piotr;
    private User stranger;
    private WorkoutCategory dance;

    @BeforeEach
    void setUp() {
        coach = em.persist(user("trener@example.com", "Jan", "Kowalski"));
        anna = em.persist(user("anna@example.com", "Anna", "Nowak"));
        piotr = em.persist(user("piotr@example.com", "Piotr", "Wiśniewski"));

        stranger = em.persist(user("obcy@example.com", "Ewa", "Obca"));
        dance = em.persist(WorkoutCategory.builder()
                .name("Taniec przeglądu").color("#9B59B6").iconName("music").build());
    }

    private static User user(String email, String firstName, String lastName) {
        return User.builder()
                .email(email).password("hash").firstName(firstName).lastName(lastName)
                .role(Role.USER).isActive(true)
                .build();
    }

    private TrainingPlan plan(User owner, LocalDate date, LocalTime time, User author) {
        return em.persist(TrainingPlan.builder()
                .user(owner).category(dance).title("Plan").plannedDate(date).plannedTime(time)
                .createdBy(author)
                .build());
    }

    private WorkoutLog log(User owner, LocalDate date, LocalTime time, TrainingPlan plan) {
        return em.persist(WorkoutLog.builder()
                .user(owner).category(dance).performedDate(date).performedTime(time)
                .durationMin(60).plan(plan)
                .build());
    }

    @Test
    @DisplayName("plany: tylko wskazane osoby, zakres domknięty obustronnie")
    void shouldReturnPlansOfGivenUsersWithinClosedRange() {
        Long annaFrom = plan(anna, FROM, null, null).getId();
        Long annaTo = plan(anna, TO, null, null).getId();
        plan(anna, FROM.minusDays(1), null, null);
        plan(anna, TO.plusDays(1), null, null);
        Long piotrMid = plan(piotr, MID, null, null).getId();

        plan(coach, MID, null, null);
        plan(stranger, MID, null, null);
        em.flush();
        em.clear();

        List<Long> ids = trainingPlanRepository
                .findForOverview(List.of(anna.getId(), piotr.getId()), FROM, TO).stream()
                .map(TrainingPlan::getId).toList();

        assertEquals(List.of(annaFrom, piotrMid, annaTo), ids);
    }

    @Test
    @DisplayName("plany: kolejność data, godzina (puste na końcu dnia), id")
    void shouldSortPlansByDateThenTimeWithNullsLast() {
        Long noTime = plan(anna, MID, null, null).getId();
        Long evening = plan(anna, MID, LocalTime.of(18, 0), null).getId();
        Long morning = plan(anna, MID, LocalTime.of(7, 0), null).getId();
        Long dayBefore = plan(anna, MID.minusDays(1), LocalTime.of(20, 0), null).getId();
        em.flush();
        em.clear();

        List<Long> ids = trainingPlanRepository.findForOverview(List.of(anna.getId()), FROM, TO).stream()
                .map(TrainingPlan::getId).toList();

        assertEquals(List.of(dayBefore, morning, evening, noTime), ids);
    }

    @Test
    @DisplayName("plany: kategoria i autor załadowane poza kontekstem — mapper nie robi N+1")
    void shouldFetchCategoryAndAuthorOfPlans() {
        plan(anna, MID, null, coach);
        plan(anna, MID, null, null);
        em.flush();
        em.clear();

        List<TrainingPlan> plans = trainingPlanRepository.findForOverview(List.of(anna.getId()), FROM, TO);
        em.clear();

        assertEquals(2, plans.size());
        assertTrue(plans.stream().allMatch(p -> Hibernate.isInitialized(p.getCategory())));

        TrainingPlan authored = plans.stream().filter(p -> p.getCreatedBy() != null).findFirst().orElseThrow();
        assertTrue(Hibernate.isInitialized(authored.getCreatedBy()));
        assertEquals("Kowalski", authored.getCreatedBy().getLastName());
        assertNull(plans.stream().filter(p -> p.getCreatedBy() == null).findFirst().orElseThrow().getCreatedBy());
    }

    @Test
    @DisplayName("wpisy: tylko wskazane osoby, zakres domknięty, także wpisy powiązane z planem")
    void shouldReturnLogsOfGivenUsersWithinClosedRange() {
        TrainingPlan annaPlan = plan(anna, MID, null, null);
        Long annaFrom = log(anna, FROM, null, null).getId();
        Long annaTo = log(anna, TO, null, null).getId();
        // Wpis powiązany z planem też ma być w odpowiedzi — front sam go pomija.
        Long annaLinked = log(anna, MID, null, annaPlan).getId();
        log(anna, FROM.minusDays(1), null, null);
        log(anna, TO.plusDays(1), null, null);
        log(coach, MID, null, null);
        log(stranger, MID, null, null);
        em.flush();
        em.clear();

        List<Long> ids = workoutLogRepository
                .findForOverview(List.of(anna.getId(), piotr.getId()), FROM, TO).stream()
                .map(WorkoutLog::getId).toList();

        assertEquals(List.of(annaFrom, annaLinked, annaTo), ids);
    }

    @Test
    @DisplayName("wpisy: kolejność rosnąca — inaczej niż w liście dziennika")
    void shouldSortLogsAscending() {
        Long later = log(anna, MID, LocalTime.of(19, 0), null).getId();
        Long noTime = log(anna, MID, null, null).getId();
        Long earlier = log(anna, MID, LocalTime.of(6, 30), null).getId();
        Long firstDay = log(anna, FROM, null, null).getId();
        em.flush();
        em.clear();

        List<Long> ids = workoutLogRepository.findForOverview(List.of(anna.getId()), FROM, TO).stream()
                .map(WorkoutLog::getId).toList();

        assertEquals(List.of(firstDay, earlier, later, noTime), ids);
    }

    @Test
    @DisplayName("wpisy: kategoria załadowana, id planu czytelne poza kontekstem bez doczytania planu")
    void shouldFetchCategoryAndExposePlanIdWithoutLoadingPlan() {
        TrainingPlan annaPlan = plan(anna, MID, null, null);
        log(anna, MID, null, annaPlan);
        em.flush();
        em.clear();

        WorkoutLog found = workoutLogRepository.findForOverview(List.of(anna.getId()), FROM, TO).getFirst();
        em.clear();

        assertTrue(Hibernate.isInitialized(found.getCategory()));
        assertEquals(false, Hibernate.isInitialized(found.getPlan()));
        assertEquals(annaPlan.getId(), found.getPlan().getId());
    }

}