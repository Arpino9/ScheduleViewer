package com.scheduleviewer.api.controller;

import com.scheduleviewer.api.service.AnimeAchievementService;
import com.scheduleviewer.domain.entity.CalendarEventsEntity;
import com.scheduleviewer.infrastructure.google.GoogleAuthService;
import com.scheduleviewer.infrastructure.google.calendar.CalendarService;
import com.scheduleviewer.infrastructure.google.spreadsheet.SpreadsheetService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AnimeAchievementControllerTest {
    private final GoogleAuthService auth = mock(GoogleAuthService.class);
    private final CalendarService calendar = mock(CalendarService.class);
    private final SpreadsheetService sheets = spy(new SpreadsheetService(auth));
    private final AnimeAchievementController controller =
            new AnimeAchievementController(auth, calendar, sheets, new AnimeAchievementService());

    @Test void unauthenticatedRequestNeverReadsSheets() throws Exception {
        MockMvcBuilders.standaloneSetup(controller).build().perform(get("/api/anime/achievements"))
                .andExpect(status().isServiceUnavailable());
        MockMvcBuilders.standaloneSetup(controller).build().perform(get("/api/anime/monthly"))
                .andExpect(status().isServiceUnavailable());
        verifyNoInteractions(sheets);
    }

    @Test void reloadUpdatesRegistrationEvenWithoutImage() throws Exception {
        when(auth.hasToken(anyString())).thenReturn(true);
        when(calendar.isInitialized()).thenReturn(true);
        var day = LocalDate.of(2026, 12, 25).atStartOfDay();
        when(calendar.findAllAnime()).thenReturn(List.of(
                new CalendarEventsEntity("作品 第1話", day, day.plusDays(1), "【視聴先】")));
        doReturn(List.of(List.of("名称"), List.of("作品 第1話", "episode")),
                List.of(List.of("名称"), List.of("作品 第1話", "episode"), List.of("作品 第2話")))
                .when(sheets).readEpisodeThumbnails();
        doReturn(List.of(List.of("番組", "作品", "cover"), List.of("ゲーム", "作品", "game")))
                .when(sheets).readThumbnails();
        var mvc = MockMvcBuilders.standaloneSetup(controller).build();
        mvc.perform(get("/api/anime/monthly?year=2026&month=13")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/anime/monthly?month=12")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/anime/monthly")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total_episodes").value(1))
                .andExpect(jsonPath("$.works[0].completed_in_month").value(true))
                .andExpect(jsonPath("$.works[0].episodes[0].watched_date").value("2026-12-25"));
        mvc.perform(get("/api/anime/monthly?year=2026&month=11")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total_works").value(0));
        mvc.perform(get("/api/anime/achievements")).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.completed_count").value(1))
                .andExpect(jsonPath("$.works[0].title_image_url").value("cover"))
                .andExpect(jsonPath("$.works[0].unlock_date").value("2026-12-25"));
        sheets.reloadEpisodeThumbnails();
        mvc.perform(get("/api/anime/achievements")).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.completed_count").value(0))
                .andExpect(jsonPath("$.works[0].missing_episodes[0]").value(2));
    }
}
