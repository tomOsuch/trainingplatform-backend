package pl.tomaszosuch.trainingplatform_backend.service.impl;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;

import java.text.Collator;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import pl.tomaszosuch.trainingplatform_backend.dto.response.AthleteOverviewResponse;
import pl.tomaszosuch.trainingplatform_backend.dto.response.CoachOverviewResponse;
import pl.tomaszosuch.trainingplatform_backend.dto.response.TrainingPlanResponse;
import pl.tomaszosuch.trainingplatform_backend.dto.response.WorkoutLogResponse;
import pl.tomaszosuch.trainingplatform_backend.entity.Cooperation;
import pl.tomaszosuch.trainingplatform_backend.entity.User;
import pl.tomaszosuch.trainingplatform_backend.enums.CooperationStatus;
import pl.tomaszosuch.trainingplatform_backend.mapper.TrainingPlanMapper;
import pl.tomaszosuch.trainingplatform_backend.mapper.WorkoutLogMapper;
import pl.tomaszosuch.trainingplatform_backend.repository.CooperationRepository;
import pl.tomaszosuch.trainingplatform_backend.repository.TrainingPlanRepository;
import pl.tomaszosuch.trainingplatform_backend.repository.WorkoutLogRepository;
import pl.tomaszosuch.trainingplatform_backend.service.CoachOverviewService;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class CoachOverviewServiceImpl implements CoachOverviewService {

    static final int MAX_RANGE_DAYS = 31;

    private static final String RANGE_ORDER_MESSAGE = "Data początkowa nie może być późniejsza niż końcowa";
    private static final String RANGE_TOO_LONG_MESSAGE =
            "Przegląd obejmuje najwyżej " + MAX_RANGE_DAYS + " dni — wybierz krótszy zakres";

    private static final Locale POLISH = Locale.of("pl", "PL");

    private final CooperationRepository cooperationRepository;
    private final TrainingPlanRepository trainingPlanRepository;
    private final WorkoutLogRepository workoutLogRepository;
    private final TrainingPlanMapper trainingPlanMapper;
    private final WorkoutLogMapper workoutLogMapper;

    @Override
    public CoachOverviewResponse overview(Long coachId, LocalDate from, LocalDate to) {

        validateRange(from, to);

        List<User> athletes = cooperationRepository
                .findByCoachIdAndStatus(coachId, CooperationStatus.ACTIVE).stream()
                .map(Cooperation::getAthlete)
                .sorted(byName())
                .toList();

        if (athletes.isEmpty()) {
            return new CoachOverviewResponse(from, to, List.of());
        }

        List<Long> athleteIds = athletes.stream().map(User::getId).toList();

        Map<Long, List<TrainingPlanResponse>> plansByAthlete = trainingPlanRepository
                .findForOverview(athleteIds, from, to).stream()
                .collect(groupingBy(plan -> plan.getUser().getId(),
                        mapping(trainingPlanMapper::toResponse, toList())));

        Map<Long, List<WorkoutLogResponse>> logsByAthlete = workoutLogRepository
                .findForOverview(athleteIds, from, to).stream()
                .collect(groupingBy(log -> log.getUser().getId(),
                        mapping(workoutLogMapper::toResponse, toList())));

        List<AthleteOverviewResponse> rows = athletes.stream()
                .map(athlete -> new AthleteOverviewResponse(
                        athlete.getId(),
                        athlete.getFirstName(),
                        athlete.getLastName(),
                        athlete.getEmail(),
                        plansByAthlete.getOrDefault(athlete.getId(), List.of()),
                        logsByAthlete.getOrDefault(athlete.getId(), List.of())))
                .toList();

        return new CoachOverviewResponse(from, to, rows);
    }

    private static void validateRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new IllegalArgumentException(RANGE_ORDER_MESSAGE);
        }
        // +1, bo zakres jest domknięty obustronnie: od poniedziałku do niedzieli to 7 dni,
        // a ChronoUnit.DAYS.between zwraca 6.
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_RANGE_DAYS) {
            throw new IllegalArgumentException(RANGE_TOO_LONG_MESSAGE);
        }
    }

    private static Comparator<User> byName() {
        Collator collator = Collator.getInstance(POLISH);
        return Comparator.comparing(User::getLastName, collator)
                .thenComparing(User::getFirstName, collator)
                .thenComparing(User::getEmail);
    }
}