package pl.tomaszosuch.trainingplatform_backend.service;

import java.time.LocalDate;

import pl.tomaszosuch.trainingplatform_backend.dto.response.CoachOverviewResponse;

public interface CoachOverviewService {

    CoachOverviewResponse overview(Long coachId, LocalDate from, LocalDate to);
}