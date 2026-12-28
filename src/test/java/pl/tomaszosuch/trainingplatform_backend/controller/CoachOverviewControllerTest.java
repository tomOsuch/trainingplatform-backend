package pl.tomaszosuch.trainingplatform_backend.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.lang.reflect.RecordComponent;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import pl.tomaszosuch.trainingplatform_backend.dto.response.AthleteOverviewResponse;
import pl.tomaszosuch.trainingplatform_backend.dto.response.CoachOverviewResponse;
import pl.tomaszosuch.trainingplatform_backend.dto.response.TrainingPlanResponse;
import pl.tomaszosuch.trainingplatform_backend.dto.response.WorkoutLogResponse;
import pl.tomaszosuch.trainingplatform_backend.entity.User;
import pl.tomaszosuch.trainingplatform_backend.enums.PlanStatus;
import pl.tomaszosuch.trainingplatform_backend.enums.Role;
import pl.tomaszosuch.trainingplatform_backend.security.JwtAuthenticationFilter;
import pl.tomaszosuch.trainingplatform_backend.service.CoachOverviewService;

@WebMvcTest(controllers = CoachOverviewController.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = JwtAuthenticationFilter.class))
@Import(CoachOverviewControllerTest.TestConfig.class)
@DisplayName("CoachOverviewControllerTest")
class CoachOverviewControllerTest {

    @TestConfiguration
    @EnableMethodSecurity
    static class TestConfig {
    }

    private static final Long COACH_ID = 1L;
    private static final LocalDate FROM = LocalDate.of(2026, 11, 23);
    private static final LocalDate TO = LocalDate.of(2026, 11, 29);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CoachOverviewService coachOverviewService;

    private User coach;

    @BeforeEach
    void setUp() {
        coach = User.builder()
                .id(COACH_ID).email("trener@example.com").firstName("Jan").lastName("Kowalski")
                .role(Role.USER).isActive(true).coach(true)
                .build();
    }

    private static TrainingPlanResponse fullPlan() {
        return new TrainingPlanResponse(10L, "Interwały", 5L, "Taniec", "#9B59B6", "music",
                FROM, LocalTime.of(18, 0), 60, "Notatka", PlanStatus.PLANNED,
                true, "Jan Kowalski", COACH_ID);
    }

    private static WorkoutLogResponse log() {
        return new WorkoutLogResponse(20L, "Trening", 5L, "Taniec", "#9B59B6", "music",
                null, FROM, null, 45, 7, null);
    }

    private ResultActions getOverview(String from, String to) throws Exception {
        return mockMvc.perform(get("/coach/overview")
                .param("from", from).param("to", to)
                .with(user(coach)));
    }

    @Test
    @DisplayName("200: zakres odesłany, wiersz podopiecznego z planami i wpisami")
    void shouldReturnOverview() throws Exception {
        when(coachOverviewService.overview(COACH_ID, FROM, TO)).thenReturn(new CoachOverviewResponse(FROM, TO,
                List.of(new AthleteOverviewResponse(2L, "Anna", "Nowak", "anna@example.com",
                        List.of(fullPlan()), List.of(log())))));

        getOverview("2026-11-23", "2026-11-29")
                .andExpect(status().isOk())
                // Daty jako ISO, bez strefy — front podpisuje okres tym, co dostał.
                .andExpect(jsonPath("$.from").value("2026-11-23"))
                .andExpect(jsonPath("$.to").value("2026-11-29"))
                .andExpect(jsonPath("$.athletes.length()").value(1))
                .andExpect(jsonPath("$.athletes[0].athleteId").value(2))
                .andExpect(jsonPath("$.athletes[0].lastName").value("Nowak"))
                .andExpect(jsonPath("$.athletes[0].plans[0].id").value(10))
                .andExpect(jsonPath("$.athletes[0].logs[0].id").value(20));

        verify(coachOverviewService).overview(COACH_ID, FROM, TO);
    }

    @Test
    @DisplayName("plan w przeglądzie ma dokładnie pola TrainingPlanResponse, łącznie z createdById")
    void shouldExposePlanWithTheSameShapeAsSingleAthleteView() throws Exception {
        when(coachOverviewService.overview(COACH_ID, FROM, TO)).thenReturn(new CoachOverviewResponse(FROM, TO,
                List.of(new AthleteOverviewResponse(2L, "Anna", "Nowak", "anna@example.com",
                        List.of(fullPlan()), List.of()))));

        RecordComponent[] components = TrainingPlanResponse.class.getRecordComponents();
        ResultActions result = getOverview("2026-11-23", "2026-11-29")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.athletes[0].plans[0].length()").value(components.length));

        for (RecordComponent component : components) {
            result.andExpect(jsonPath("$.athletes[0].plans[0]." + component.getName()).exists());
        }

        result.andExpect(jsonPath("$.athletes[0].plans[0].createdById").value(COACH_ID));
    }

    @Test
    @DisplayName("podopieczny bez niczego w zakresie: puste tablice, nie brak pól")
    void shouldSerializeEmptyRowsAsEmptyArrays() throws Exception {
        when(coachOverviewService.overview(COACH_ID, FROM, TO)).thenReturn(new CoachOverviewResponse(FROM, TO,
                List.of(new AthleteOverviewResponse(3L, "Piotr", "Wiśniewski", "piotr@example.com",
                        List.of(), List.of()))));

        getOverview("2026-11-23", "2026-11-29")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.athletes[0].plans").isArray())
                .andExpect(jsonPath("$.athletes[0].plans").isEmpty())
                .andExpect(jsonPath("$.athletes[0].logs").isArray())
                .andExpect(jsonPath("$.athletes[0].logs").isEmpty());
    }

    @Test
    @DisplayName("brak podopiecznych: 200 z pustą listą, nie 403")
    void shouldReturnEmptyListNotForbidden() throws Exception {
        when(coachOverviewService.overview(COACH_ID, FROM, TO))
                .thenReturn(new CoachOverviewResponse(FROM, TO, List.of()));

        getOverview("2026-11-23", "2026-11-29")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.athletes").isArray())
                .andExpect(jsonPath("$.athletes").isEmpty());
    }

    @Test
    @DisplayName("brak parametru to: 400 z nazwą parametru, serwis nie jest wołany")
    void shouldReturn400WhenParameterMissing() throws Exception {
        mockMvc.perform(get("/coach/overview").param("from", "2026-11-23").with(user(coach)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Brak wymaganego parametru żądania: to"));

        verify(coachOverviewService, never()).overview(anyLong(), any(), any());
    }

    @Test
    @DisplayName("data w złym formacie: 400, serwis nie jest wołany")
    void shouldReturn400ForMalformedDate() throws Exception {
        getOverview("23.11.2026", "2026-11-29")
                .andExpect(status().isBadRequest());

        verify(coachOverviewService, never()).overview(anyLong(), any(), any());
    }

    @Test
    @DisplayName("zakres odrzucony przez serwis: 400 z komunikatem serwisu, bez mapy errors")
    void shouldReturn400WithServiceMessage() throws Exception {
        when(coachOverviewService.overview(COACH_ID, TO, FROM))
                .thenThrow(new IllegalArgumentException("Data początkowa nie może być późniejsza niż końcowa"));

        getOverview("2026-11-29", "2026-11-23")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Data początkowa nie może być późniejsza niż końcowa"))
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

}