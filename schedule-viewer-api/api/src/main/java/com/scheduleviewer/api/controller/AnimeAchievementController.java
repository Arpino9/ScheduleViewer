package com.scheduleviewer.api.controller;

import com.scheduleviewer.api.service.AnimeAchievementService;
import com.scheduleviewer.infrastructure.google.GoogleAuthService;
import com.scheduleviewer.infrastructure.google.calendar.CalendarService;
import com.scheduleviewer.infrastructure.google.spreadsheet.SpreadsheetService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;

@RestController
public record AnimeAchievementController(GoogleAuthService auth, CalendarService calendar,
                                         SpreadsheetService sheets, AnimeAchievementService service) {
    @GetMapping("/api/anime/achievements")
    public AnimeAchievementService.Result achievements() {
        if (!auth.hasToken("token_Sheets") || !auth.hasToken("token_Calendar") || !calendar.isInitialized())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        var episodes = sheets.episodeNames();
        if (episodes.isEmpty()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        return service.calculate(episodes, sheets.animeTitleImages(), calendar.findAllAnime(),
                LocalDate.now(ZoneId.of("Asia/Tokyo")));
    }
}
