package com.scheduleviewer.api.controller;

import com.scheduleviewer.api.service.AchievementTotals;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public record AchievementController(AchievementTotals totals) {
    static void validateYear(int year) {
        if (year < 1 || year > 9999) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    @GetMapping("/api/achievements/total")
    public AchievementTotals.Report total() {
        return totals.get();
    }
}
