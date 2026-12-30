package com.scheduleviewer.api.controller;

import com.scheduleviewer.api.service.AnimeAchievementService;
import com.scheduleviewer.infrastructure.google.GoogleAuthService;
import com.scheduleviewer.infrastructure.google.calendar.CalendarService;
import com.scheduleviewer.infrastructure.google.spreadsheet.SpreadsheetService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.time.ZoneId;

@RestController
public record AnimeAchievementController(GoogleAuthService auth, CalendarService calendar,
                                         SpreadsheetService sheets, AnimeAchievementService service) {
    @GetMapping("/api/anime/achievements")
    public AnimeAchievementService.Result achievements() {
        return service.calculate(registeredEpisodes(), sheets.animeTitleImages(), calendar.findAllAnime(),
                LocalDate.now(ZoneId.of("Asia/Tokyo")));
    }

    @GetMapping("/api/anime/annual")
    public AnimeAchievementService.Annual annual(@RequestParam("year") int year) {
        AchievementController.validateYear(year);
        return service.annual(registeredEpisodes(), sheets.animeTitleImages(), calendar.findAllAnime(),
                year, LocalDate.now(ZoneId.of("Asia/Tokyo")));
    }

    @GetMapping("/api/anime/monthly")
    public AnimeAchievementService.Monthly monthly(@RequestParam(value = "year", required = false) Integer year,
                                                   @RequestParam(value = "month", required = false) Integer month) {
        if ((year == null) != (month == null) || year != null && (year < 1 || year > 9999 || month < 1 || month > 12))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return service.monthly(registeredEpisodes(), sheets.animeTitleImages(), calendar.findAllAnime(),
                year == null ? null : YearMonth.of(year, month), LocalDate.now(ZoneId.of("Asia/Tokyo")));
    }

    private Collection<String> registeredEpisodes() {
        if (!auth.hasToken("token_Sheets") || !auth.hasToken("token_Calendar") || !calendar.isInitialized())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        var episodes = sheets.episodeNames();
        if (episodes.isEmpty()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        return episodes;
    }
}
