package pl.tomaszosuch.trainingplatform_backend.dto.response;

import java.util.List;

public record AthleteOverviewResponse(
        Long athleteId,
        String firstName,
        String lastName,
        String email,
        List<TrainingPlanResponse> plans,
        List<WorkoutLogResponse> logs
) {
}
