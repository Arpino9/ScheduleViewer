package com.scheduleviewer.api.service;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.scheduleviewer.domain.entity.CalendarEventsEntity;
import com.scheduleviewer.infrastructure.google.calendar.CalendarService;
import com.scheduleviewer.infrastructure.google.spreadsheet.SpreadsheetService;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public record SteamRecords(CalendarService calendar, SpreadsheetService sheets) {
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Monthly(int year, int month, int totalAchievements, List<Unlock> achievements) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Unlock(String title, String achievementName, String iconUrl,
                         @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate unlockedDate) {}

    public Monthly report(YearMonth requested, Integer year, boolean latestMonth) {
        var events = calendar.findAllEvents().stream()
                .filter(e -> year == null || e.getStartDate().getYear() == year)
                .filter(e -> requested == null || requested.equals(YearMonth.from(e.getStartDate())))
                .sorted(Comparator.comparing(CalendarEventsEntity::getStartDate).reversed()).toList();
        YearMonth selected = requested;
        List<Unlock> unlocks = new ArrayList<>();
        for (var event : events) {
            var date = event.getStartDate().toLocalDate();
            if (selected != null && !selected.equals(YearMonth.from(date))) break;
            var match = sheets.findAchievement(event.getTitle(), event.getDescription());
            if (match.isEmpty()) continue;
            if (latestMonth) selected = YearMonth.from(date);
            var row = match.get();
            unlocks.add(new Unlock(row.gameTitle(), row.achievementName(), row.imageUrl(), date));
        }
        if (!latestMonth) return new Monthly(year == null ? 0 : year, 0, unlocks.size(), unlocks);
        if (selected == null) selected = YearMonth.now(ZoneId.of("Asia/Tokyo"));
        return new Monthly(selected.getYear(), selected.getMonthValue(), unlocks.size(), unlocks);
    }
}
