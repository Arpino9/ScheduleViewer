package com.scheduleviewer.api.controller;

import com.scheduleviewer.api.service.ExerciseAchievements;
import com.scheduleviewer.infrastructure.google.health.GoogleHealthApiService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;

@RestController
@RequestMapping("/api/exercise")
public record ExerciseController(GoogleHealthApiService health) {
    @GetMapping("/annual")
    public ExerciseAchievements.Monthly annual(@RequestParam("year") int year) {
        AchievementController.validateYear(year);
        return report(null, year, LocalDate.now(ZoneId.of("Asia/Tokyo")));
    }

    @GetMapping("/monthly")
    public ExerciseAchievements.Monthly monthly(@RequestParam(value = "year", required = false) Integer year,
                                                @RequestParam(value = "month", required = false) Integer month) {
        if ((year == null) != (month == null) || year != null && (year < 1 || year > 9999 || month < 1 || month > 12))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var today = LocalDate.now(ZoneId.of("Asia/Tokyo"));
        var selected = year == null ? YearMonth.from(today) : YearMonth.of(year, month);
        return report(selected, null, today);
    }

    private ExerciseAchievements.Monthly report(YearMonth selected, Integer year, LocalDate today) {
        try {
            return ExerciseAchievements.aggregate(health.getExerciseHistory(), selected, year, today);
        } catch (GoogleHealthApiService.HealthAccessException e) {
            throw new ResponseStatusException(HttpStatus.valueOf(e.getStatus()));
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        }
    }
}
