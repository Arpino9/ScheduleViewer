package com.scheduleviewer.api.service;

import com.scheduleviewer.domain.entity.CalendarEventsEntity;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;

class AnimeAchievementServiceTest {
    final AnimeAchievementService service = new AnimeAchievementService();
    final LocalDate today = LocalDate.of(2026, 12, 29);

    CalendarEventsEntity view(String name, LocalDate day) {
        return new CalendarEventsEntity(name, day.atStartOfDay(), day.plusDays(1).atStartOfDay(), "【視聴先】Amazon");
    }

    List<String> episodes(String title, int from, int to) {
        return IntStream.rangeClosed(from, to).mapToObj(n -> title + " 第" + n + "話").toList();
    }

    @Test void monthlyUsesAllProvidersAndFullHistoryForCompletion() {
        var baka = episodes("バカとテストと召喚獣", 1, 13);
        var ama = episodes("甘々と稲妻", 1, 12);
        var rows = new ArrayList<>(baka);
        rows.addAll(ama);
        var history = new ArrayList<CalendarEventsEntity>();
        for (var series : List.of(baka, ama))
            series.stream().limit(11).forEach(name -> history.add(view(name, LocalDate.of(2026, 11, 30))));
        history.add(view(baka.getLast(), today));
        history.add(view(baka.get(11), today));
        var day = today.minusDays(4).atStartOfDay();
        history.add(new CalendarEventsEntity(ama.getLast(), day, day.plusDays(1),
                "\n【サブタイトル】\r\n最終回\r\n\r\n【視聴先】\ndアニメストア"));
        history.add(view("話数なし", today.plusMonths(2)));
        var report = service.monthly(rows, Map.of("甘々と稲妻", "cover"), history, null, today.plusMonths(1));
        assertEquals(12, report.month());
        assertEquals(3, report.totalEpisodes());
        assertEquals(2, report.totalWorks());
        assertTrue(report.works().stream().allMatch(AnimeAchievementService.MonthlyWork::completedInMonth));
        assertEquals(List.of(new AnimeAchievementService.Episode(12, "", today),
                new AnimeAchievementService.Episode(13, "", today)), report.works().getFirst().episodes());
        assertEquals("cover", report.works().getLast().titleImageUrl());
        assertEquals(new AnimeAchievementService.Episode(12, "最終回", day.toLocalDate()),
                report.works().getLast().episodes().getFirst());
    }

    @Test void monthlyIncludesBothBoundariesAndReplaysWithoutUnlockingAgain() {
        var rows = episodes("作品", 1, 1);
        var month = YearMonth.from(today);
        var history = List.of(view(rows.getFirst(), month.atDay(1).minusDays(1)),
                view(rows.getFirst(), month.atDay(1)), view(rows.getFirst(), month.atEndOfMonth()),
                view(rows.getFirst(), month.atEndOfMonth().plusDays(1)));
        var work = service.monthly(rows, Map.of(), history, month, today).works().getFirst();
        assertEquals(2, work.episodeCount());
        assertFalse(work.completedInMonth());
        assertTrue(service.monthly(rows, Map.of(), history, month.plusMonths(2), today).works().isEmpty());
    }

    @Test void currentRegistrationAndFirstViewsDetermineUnlock() {
        var rows = episodes("バカとテストと召喚獣", 1, 13);
        var history = new ArrayList<>(rows.stream().limit(12).map(r -> view(r, today.minusDays(2))).toList());
        var work = service.calculate(rows, Map.of(), history, today).works().getFirst();
        assertNull(work.unlockDate());
        assertEquals(List.of(13), work.missingEpisodes());
        history.add(view(rows.getLast(), today.minusDays(1)));
        history.addFirst(view(rows.getFirst(), today));
        var result = service.calculate(rows, Map.of(), history, today);
        assertEquals(today.minusDays(1), result.works().getFirst().unlockDate());
        assertEquals(13, result.summary().totalWatchedEpisodes());
        assertTrue(result.achievements().stream().anyMatch(a -> a.name().equals("再視聴") && today.equals(a.unlockDate())));
    }

    @Test void splitSeriesAndNormalization() {
        var rows = episodes("遊☆戯☆王VRAINS Ai編", 104, 120);
        var events = rows.stream().map(r -> view(r.replace("VRAINS Ai", "ｖｒａｉｎｓ_ＡＩ"), today)).toList();
        var work = service.calculate(rows, Map.of("遊☆戯☆王VRAINS_Ai編","cover"), events, today).works().getFirst();
        assertEquals("見た", work.status());
        assertEquals(17, work.watchedCount());
        assertEquals("cover", work.titleImageUrl());
        assertEquals("silver", work.rarity());
    }

    @Test void statusBoundaries() {
        var rows = episodes("A", 1, 2);
        var quarter = today.minusMonths(3);
        var year = today.minusYears(1);
        Map.of(quarter,"見てる", quarter.minusDays(1),"一時中断", year,"一時中断", year.minusDays(1),"視聴中止")
                .forEach((date, status) -> assertEquals(status, service.calculate(rows, Map.of(),
                        List.of(view(rows.getFirst(), date)), today).works().getFirst().status()));
        var counts = service.calculate(rows, Map.of(), List.of(view("A OVA 第1話", today)), today).summary().statusCounts();
        assertEquals(1, counts.get("見たい"));
        assertEquals(1, counts.get("判定不能"));
    }

    @Test void specialAwards() {
        for (int size : List.of(11, 12, 50, 51, 100)) {
            var rows = episodes("A", 1, size);
            for (int days : List.of(2, 3)) {
                var events = rows.stream().map(r -> view(r, r.equals(rows.getLast()) ? today : today.minusDays(days))).toList();
                var awards = service.calculate(rows, Map.of(), events, today).achievements();
                assertEquals(size >= 12 && days == 2, awards.stream().anyMatch(a -> a.name().equals("一気見")));
                assertEquals(size > 50, awards.stream().anyMatch(a -> a.name().equals("長編制覇")));
                assertTrue(awards.stream().anyMatch(a -> a.detail().equals("あと9作品")));
                assertEquals(size == 100, awards.stream().anyMatch(a -> a.id().equals("episodes-100") && today.equals(a.unlockDate())));
            }
        }
    }
}
