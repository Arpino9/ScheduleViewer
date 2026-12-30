package com.scheduleviewer.api.service;

import com.scheduleviewer.domain.entity.ExerciseEntity;
import com.scheduleviewer.infrastructure.google.health.GoogleHealthApiService.ExerciseHistory;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ExerciseAchievementsTest {
    private final LocalDate day = LocalDate.of(2026, 11, 3);
    private final YearMonth month = YearMonth.from(day);

    private ExerciseEntity gym(LocalDate date, String notes) {
        var start = date.atTime(23, 30).atOffset(ZoneOffset.ofHours(9));
        return new ExerciseEntity("STRENGTH_TRAINING", "", start, start.plusHours(1), 3600, true,
                notes, "", false, 250d);
    }

    private ExerciseAchievements.Badge badge(ExerciseAchievements.Monthly report, String title, int target) {
        return report.badges().stream().filter(b -> b.title().equals(title) && b.target() == target).findFirst().orElseThrow();
    }

    @Test void countsDaysOnceAndIncludesOlderRepsButOnlySelectedMonthTotals() {
        var history = new ExerciseHistory(List.of(gym(day.minusDays(3), "チェストプレス 25kg×55回"),
                gym(day, "1. チェストプレス25kg×45回<br>②レッグプレス\n30kg×45回\nトレッドミル"),
                gym(day, "")), Map.of(day, 90000L, day.plusDays(1), 10000L), Map.of(day, 9999999L));
        var report = ExerciseAchievements.calculate(history, month, day.plusDays(1));
        assertEquals(1, report.visits());
        assertEquals(2, badge(report, "ジム累計", 10).progress());
        assertEquals(day, badge(report, "チェストプレス", 100).unlockedOn());
        assertEquals(45, badge(report, "レッグプレス", 100).progress());
        assertEquals(day.plusDays(1), badge(report, "累計歩数", 100000).unlockedOn());
        assertNull(badge(report, "歩行距離", 10).unlockedOn());
        assertEquals(500, report.kcal());
        assertEquals(day.plusDays(1), report.days().getFirst().date());
        assertEquals(2, report.days().getLast().sessions().size());
        var empty = ExerciseAchievements.calculate(history, month.plusMonths(1), day.plusMonths(1));
        assertTrue(empty.days().isEmpty());
        assertEquals(0, empty.visits());
        assertEquals(0, empty.steps());
    }

    @Test void streakUsesMondayAndRetainsFirstUnlockAfterGap() {
        var sessions = new ArrayList<ExerciseEntity>();
        for (int i : new int[]{0, 5, 6, 13, 20, 35}) sessions.add(gym(day.plusDays(i), ""));
        var history = new ExerciseHistory(sessions, Map.of(), Map.of());
        var report = ExerciseAchievements.calculate(history, month, day.plusDays(35));
        assertEquals(day.plusDays(20), badge(report, "連続ジム", 4).unlockedOn());
        assertEquals(1, badge(report, "連続ジム", 8).progress());
        assertEquals(day.plusDays(13), badge(report, "月間ジム", 4).unlockedOn());
        assertEquals(day.plusDays(13), badge(report, "運動消費", 1000).unlockedOn());
    }
}
