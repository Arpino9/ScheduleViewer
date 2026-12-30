package com.scheduleviewer.api.controller;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.scheduleviewer.domain.entity.CalendarEventsEntity;
import com.scheduleviewer.infrastructure.google.GoogleAuthService;
import com.scheduleviewer.infrastructure.google.calendar.CalendarService;
import com.scheduleviewer.infrastructure.google.spreadsheet.SpreadsheetService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@RestController
@RequestMapping("/api/steam")
public record SteamController(CalendarService calendar, SpreadsheetService sheets, GoogleAuthService auth) {
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Monthly(int year, int month, int totalAchievements, List<Unlock> achievements) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Unlock(String title, String achievementName, String iconUrl,
                         @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate unlockedDate) {}

    @GetMapping("/monthly")
    public Monthly monthly(@RequestParam(value = "year", required = false) Integer year,
                           @RequestParam(value = "month", required = false) Integer month) {
        if ((year == null) != (month == null) || year != null && (year < 1 || year > 9999 || month < 1 || month > 12))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (!auth.hasToken("token_Sheets") || !auth.hasToken("token_Calendar") || !calendar.isInitialized())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);

        YearMonth requested = year == null ? null : YearMonth.of(year, month);
        var events = calendar.findAllEvents().stream()
                .filter(e -> requested == null || requested.equals(YearMonth.from(e.getStartDate())))
                .sorted(Comparator.comparing(CalendarEventsEntity::getStartDate).reversed()).toList();
        YearMonth selected = requested;
        List<Unlock> unlocks = new ArrayList<>();
        for (var event : events) {
            var date = event.getStartDate().toLocalDate();
            if (selected != null && !selected.equals(YearMonth.from(date))) break;
            var match = sheets.findAchievement(event.getTitle(), event.getDescription());
            if (match.isEmpty()) continue;
            selected = YearMonth.from(date);
            var row = match.get();
            unlocks.add(new Unlock(row.gameTitle(), row.achievementName(), row.imageUrl(), date));
        }
        if (selected == null) selected = YearMonth.now(ZoneId.of("Asia/Tokyo"));
        return new Monthly(selected.getYear(), selected.getMonthValue(), unlocks.size(), unlocks);
    }
}
