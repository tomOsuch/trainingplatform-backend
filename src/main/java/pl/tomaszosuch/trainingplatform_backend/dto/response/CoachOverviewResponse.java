package pl.tomaszosuch.trainingplatform_backend.dto.response;

import java.time.LocalDate;
import java.util.List;

public record CoachOverviewResponse(
        LocalDate from,
        LocalDate to,
        List<AthleteOverviewResponse> athletes
) {
}
