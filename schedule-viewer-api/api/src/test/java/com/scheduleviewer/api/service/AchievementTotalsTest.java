package com.scheduleviewer.api.service;

import com.scheduleviewer.domain.entity.CalendarEventsEntity;
import com.scheduleviewer.domain.entity.ExerciseEntity;
import com.scheduleviewer.infrastructure.google.GoogleAuthService;
import com.scheduleviewer.infrastructure.google.calendar.CalendarService;
import com.scheduleviewer.infrastructure.google.health.GoogleHealthApiService;
import com.scheduleviewer.infrastructure.google.spreadsheet.SpreadsheetService;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AchievementTotalsTest {
    private final GoogleAuthService auth = mock(GoogleAuthService.class);
    private final CalendarService calendar = mock(CalendarService.class);
    private final SpreadsheetService sheets = mock(SpreadsheetService.class);
    private final GoogleHealthApiService health = mock(GoogleHealthApiService.class);
    private final AnimeAchievementService anime = new AnimeAchievementService();
    private final AchievementTotals service = new AchievementTotals(auth, calendar, sheets, health, anime);
    private final LocalDate day = LocalDate.of(2026, 1, 1);

    private CalendarEventsEntity event(String name, LocalDate date) {
        return new CalendarEventsEntity(name, date.atStartOfDay(), date.plusDays(1).atStartOfDay(), "");
    }

    @Test void annualUsesFirstCompletionAndAllViewings() {
        var names = List.of("バカとテストと召喚獣第1話", "バカとテストと召喚獣第2話", "キルミーベイベー第1話");
        var events = List.of(event(names.getFirst(), day.minusDays(1)), event(names.get(1), day),
                event(names.getLast(), day.plusMonths(3)), event(names.getLast(), day.plusYears(1)),
                event("別作品第1話", day));
        var report = anime.annual(names, Map.of(), events, 2026, day);
        assertEquals(3, report.totalEpisodes());
        assertEquals(2, report.totalWorks());
        assertEquals("キルミーベイベー", report.works().getFirst().title());
        assertTrue(anime.annual(names, Map.of(), events, 2027, day).works().isEmpty());
        assertEquals(0, anime.annual(names, Map.of(), events, 2024, day).totalEpisodes());
    }

    @Test void ranksAcrossCategoriesCachesAndRechecksAccess() throws Exception {
        when(auth.hasToken(anyString())).thenReturn(true);
        when(calendar.isInitialized()).thenReturn(true);
        when(sheets.episodeNames()).thenReturn(Set.of("A第1話","A第2話","B第1話","B第2話","B第3話","B第4話"));
        when(calendar.findAllAnime()).thenReturn(List.of(event("B第1話", day), event("B第2話", day), event("A第1話", day)));
        when(calendar.findAllBooks()).thenReturn(List.of(event("読了", day)));
        when(health.getExerciseHistory()).thenReturn(new GoogleHealthApiService.ExerciseHistory(
                List.of(), Map.of(LocalDate.of(2020, 1, 1), 90000L), Map.of()));
        var report = service.get();
        assertEquals(1, report.unlocked());
        assertEquals(1d / report.total(), report.rate());
        assertEquals(5, report.next().size());
        assertEquals("運動", report.next().getFirst().category());
        assertEquals("A", report.next().get(1).title());
        assertEquals("B", report.next().get(2).title());
        assertTrue(report.next().stream().allMatch(b -> b.date() == null));
        assertSame(report, service.get());
        verify(calendar).findAllEvents();
        when(auth.hasToken("token_Sheets")).thenReturn(false);
        when(health.getExerciseHistory()).thenThrow(new GoogleHealthApiService.HealthAccessException(401));
        var partial = service.get();
        assertNull(partial.visits());
        assertNull(partial.anime());
        assertNull(partial.steam());
        assertEquals(1, partial.total());
        verify(sheets).episodeNames();
        verifyNoMoreInteractions(sheets);
    }

    @Test void totalIncludesHomeBadgesOnceAndKeepsGymVisitsSeparate() throws Exception {
        var start = day.atStartOfDay().atOffset(ZoneOffset.ofHours(9));
        var session = new ExerciseEntity("STRENGTH_TRAINING", "ダンベル(3kg)",
                start, start.plusMinutes(10), 600, true, "100回", "", false, null);
        when(health.getExerciseHistory()).thenReturn(new GoogleHealthApiService.ExerciseHistory(
                List.of(session), Map.of(), Map.of()));
        var report = service.get();
        assertEquals(0L, report.visits());
        assertEquals(1, report.training().homeDays());
        assertEquals(300, report.training().home().getFirst().kg().intValueExact());
        assertEquals(1, report.unlocked());
        assertEquals("宅トレ · ダンベル 100回", report.badges().getFirst().title());
    }
}
