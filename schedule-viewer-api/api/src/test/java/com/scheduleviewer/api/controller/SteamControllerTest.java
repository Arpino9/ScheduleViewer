package com.scheduleviewer.api.controller;

import com.scheduleviewer.domain.entity.CalendarEventsEntity;
import com.scheduleviewer.infrastructure.google.GoogleAuthService;
import com.scheduleviewer.infrastructure.google.calendar.CalendarService;
import com.scheduleviewer.infrastructure.google.spreadsheet.SpreadsheetService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SteamControllerTest {
    private final GoogleAuthService auth = mock(GoogleAuthService.class);
    private final CalendarService calendar = mock(CalendarService.class);
    private final SpreadsheetService sheets = spy(new SpreadsheetService(auth));
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new SteamController(calendar, sheets, auth)).build();

    @Test void validatesBeforeReadingSheets() throws Exception {
        mvc.perform(get("/api/steam/monthly?year=2026")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/steam/monthly?year=2026&month=13")).andExpect(status().isBadRequest());
        when(auth.hasToken("token_Calendar")).thenReturn(true);
        mvc.perform(get("/api/steam/monthly")).andExpect(status().isServiceUnavailable());
        verifyNoInteractions(sheets, calendar);
    }

    @Test void latestMatchingMonthAndExplicitMonths() throws Exception {
        when(auth.hasToken(anyString())).thenReturn(true);
        when(calendar.isInitialized()).thenReturn(true);
        doReturn(List.of(List.of("game", "name", "url"), List.of("Game", "Win [1", "icon.png"),
                List.of("Game", "Start"))).when(sheets).readAchievements();
        var day = LocalDateTime.of(2026, 12, 1, 0, 0);
        var end = day.plusMonths(1);
        when(calendar.findAllEvents()).thenReturn(List.of(
                new CalendarEventsEntity("Start", day, day.plusHours(1), "【Game】"),
                new CalendarEventsEntity("Start", day.minusMinutes(1), day, "【Game】"),
                new CalendarEventsEntity("Other", end, end.plusDays(1), "【Game】"),
                new CalendarEventsEntity("", day.plusDays(1), day.plusDays(2), "【Game】"),
                new CalendarEventsEntity("Win [1]", end.minusMinutes(1), end, "【Game】")));
        mvc.perform(get("/api/steam/annual?year=2026")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total_achievements").value(4));
        mvc.perform(get("/api/steam/annual?year=2025")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total_achievements").value(0));
        mvc.perform(get("/api/steam/monthly")).andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(2026)).andExpect(jsonPath("$.month").value(12))
                .andExpect(jsonPath("$.total_achievements").value(3))
                .andExpect(jsonPath("$.achievements[0].title").value("Game"))
                .andExpect(jsonPath("$.achievements[0].icon_url").value("icon.png"))
                .andExpect(jsonPath("$.achievements[0].unlocked_date").value("2026-12-31"))
                .andExpect(jsonPath("$.achievements[1].achievement_name").doesNotExist())
                .andExpect(jsonPath("$.achievements[2].achievement_name").value("Start"))
                .andExpect(jsonPath("$.achievements[2].icon_url").doesNotExist());
        mvc.perform(get("/api/steam/monthly?year=2026&month=11")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total_achievements").value(1));
        mvc.perform(get("/api/steam/monthly?year=2027&month=1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total_achievements").value(0))
                .andExpect(jsonPath("$.achievements").isEmpty());
    }
}
