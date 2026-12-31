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
        var all = ExerciseAchievements.aggregate(history, null, null, day.plusDays(1));
        assertEquals(2, badge(all, "ジム累計", 10).progress());
        assertEquals(day, badge(report, "チェストプレス", 100).unlockedOn());
        assertEquals(45, badge(all, "レッグプレス", 100).progress());
        assertEquals(day.plusDays(1), badge(report, "累計歩数", 100000).unlockedOn());
        assertNull(badge(all, "歩行距離", 10).unlockedOn());
        assertEquals(500, report.kcal());
        assertEquals(day.plusDays(1), report.days().getFirst().date());
        assertEquals(2, report.days().getLast().sessions().size());
        var empty = ExerciseAchievements.calculate(history, month.plusMonths(1), day.plusMonths(1));
        assertTrue(empty.days().isEmpty());
        assertEquals(0, empty.visits());
        assertEquals(0, empty.steps());
    }

    @Test void annualCountsMonthlyUnlocksAndExcludesExpiredGoals() {
        var sessions = new ArrayList<ExerciseEntity>();
        for (int i = 0; i < 5; i++) {
            sessions.add(gym(day.plusDays(i), ""));
            sessions.add(gym(day.minusMonths(1).plusDays(i), ""));
        }
        sessions.add(gym(day.minusYears(1), ""));
        var history = new ExerciseHistory(sessions, Map.of(day, 125L), Map.of(day, 1250000L));
        var annual = ExerciseAchievements.aggregate(history, null, 2026, day.plusDays(5));
        assertEquals(10, annual.visits());
        assertEquals(125, annual.steps());
        assertEquals(1.25, annual.km());
        assertEquals(2500, annual.kcal());
        assertEquals(2, annual.badges().stream().filter(b -> b.title().contains("月間ジム")).count());
        assertEquals(10, badge(annual, "年間ジム", 25).progress());
        assertTrue(annual.badges().stream().allMatch(b -> b.unlockedOn() == null
                ? b.title().equals("年間ジム") : b.unlockedOn().getYear() == 2026));
        var all = ExerciseAchievements.aggregate(history, null, null, day.plusDays(5));
        assertEquals(5, badge(all, "2026年11月 月間ジム", 8).progress());
        assertFalse(all.badges().stream().anyMatch(b -> b.title().startsWith("2026年10月") && b.unlockedOn() == null));
    }

    @Test void decemberOnlyShowsMonthlyGoalsAndUnlocksFromDecember() {
        var end = LocalDate.of(2026, 12, 29);
        var sessions = new ArrayList<ExerciseEntity>();
        for (int i = 0; i < 21; i++) sessions.add(gym(day.plusDays(i), "プレス10回"));
        for (int i = 0; i < 4; i++) sessions.add(gym(end.minusDays(i), ""));
        sessions.add(gym(end, ""));
        var history = new ExerciseHistory(sessions, Map.of(), Map.of());
        var report = ExerciseAchievements.calculate(history, YearMonth.from(end), end);
        assertEquals(4, report.visits());
        assertEquals(4, report.days().size());
        assertEquals(1250, report.kcal());
        assertEquals(end, badge(report, "月間ジム", 4).unlockedOn());
        assertEquals(4, badge(report, "月間ジム", 8).progress());
        assertEquals(4, badge(report, "月間ジム", 12).progress());
        assertEquals(end, badge(report, "年間ジム", 25).unlockedOn());
        assertTrue(report.badges().stream().skip(3).allMatch(b -> b.unlockedOn() != null
                && YearMonth.from(b.unlockedOn()).equals(YearMonth.from(end))));
        assertFalse(report.badges().stream().anyMatch(b -> b.title().equals("プレス")));
    }

    @Test void yearlyGoalsResetAndOnlyActiveYearKeepsProgressInTotals() {
        var first = LocalDate.of(2025, 1, 1);
        var sessions = new ArrayList<ExerciseEntity>();
        for (int i = 0; i < 50; i++) sessions.add(gym(first.plusDays(i), ""));
        sessions.add(gym(day, ""));
        var history = new ExerciseHistory(sessions, Map.of(), Map.of());
        var past = ExerciseAchievements.aggregate(history, null, 2025, day);
        assertEquals(first.plusDays(24), badge(past, "年間ジム", 25).unlockedOn());
        assertEquals(first.plusDays(49), badge(past, "年間ジム", 50).unlockedOn());
        assertEquals(50, badge(past, "年間ジム", 100).progress());
        var all = ExerciseAchievements.aggregate(history, null, null, day);
        assertEquals(1, badge(all, "2026年 年間ジム", 25).progress());
        assertEquals(2, all.badges().stream().filter(b -> b.title().equals("2025年 年間ジム")).count());
        var empty = ExerciseAchievements.aggregate(history, null, 2024, day);
        assertEquals(3, empty.badges().size());
        assertTrue(empty.badges().stream().allMatch(b -> b.progress() == 0));
    }

    @Test void streakUsesMondayAndRetainsFirstUnlockAfterGap() {
        var sessions = new ArrayList<ExerciseEntity>();
        for (int i : new int[]{0, 5, 6, 13, 20, 35}) sessions.add(gym(day.plusDays(i), ""));
        var history = new ExerciseHistory(sessions, Map.of(), Map.of());
        var report = ExerciseAchievements.calculate(history, month, day.plusDays(35));
        assertEquals(day.plusDays(20), badge(report, "連続ジム", 4).unlockedOn());
        var all = ExerciseAchievements.aggregate(history, null, null, day.plusDays(35));
        assertEquals(1, badge(all, "連続ジム", 8).progress());
        assertEquals(day.plusDays(13), badge(report, "月間ジム", 4).unlockedOn());
        assertEquals(day.plusDays(13), badge(report, "運動消費", 1000).unlockedOn());
    }
    @Test void separatesMixedSessionsAndCountsEachMachineOncePerSession() {
        var history = new ExerciseHistory(List.of(
                gym(day.minusYears(1), "プレス 100kg×90回"),
                gym(day, "プレス 25kg×10回×2セット、20kg×10回<br>ダンベル（３ｋｇ） / ４５回"),
                gym(day, "プレス\n30kg\n10回"), gym(day, "ダンベル(2.5kg)\n10回")), Map.of(), Map.of());
        var report = ExerciseAchievements.calculate(history, month, day);
        assertEquals(1, report.visits());
        var training = report.training();
        assertEquals(1, training.homeDays());
        assertEquals(2, training.machines().getFirst().sessions());
        assertEquals(40, training.machines().getFirst().reps());
        assertEquals(1000, training.machineKg().doubleValue());
        assertEquals(55, training.home().getFirst().reps());
        assertEquals(160, training.home().getFirst().kg().doubleValue());
        assertEquals(day, badge(report, "マシン総重量", 10).unlockedOn());
        assertEquals(1000, ExerciseAchievements.aggregate(history, null, 2026, day).training().machineKg().doubleValue());
        var all = ExerciseAchievements.aggregate(history, null, null, day);
        assertEquals(10000, all.training().machineKg().doubleValue());
        assertEquals(3, all.training().machines().getFirst().sessions());
    }

    @Test void homeDaysAndBadgesUseFirstUnlockAndIgnoreLaterMonths() {
        var sessions = new ArrayList<ExerciseEntity>();
        for (int i = 0; i < 10; i++) sessions.add(gym(day.plusDays(i), "腕立て伏せ / 10回"));
        sessions.add(gym(day, "プランク<br>45回\nスクワット 15回"));
        sessions.add(gym(day.plusMonths(1), "プランク 100回"));
        var history = new ExerciseHistory(sessions, Map.of(), Map.of());
        var report = ExerciseAchievements.calculate(history, month, day.plusMonths(1));
        assertEquals(0, report.visits());
        assertEquals(10, report.training().homeDays());
        assertTrue(report.days().getLast().sessions().getFirst().home());
        assertTrue(report.training().machines().isEmpty());
        var badges = report.training().homeBadges();
        assertTrue(badges.stream().anyMatch(b -> b.title().equals("プランク") && b.progress() == 45));
        assertTrue(badges.stream().anyMatch(b -> b.title().equals("腕立て伏せ") && day.plusDays(9).equals(b.unlockedOn())));
        assertTrue(badges.stream().anyMatch(b -> b.title().equals("宅トレ累計") && day.plusDays(9).equals(b.unlockedOn())));
        assertTrue(badges.stream().anyMatch(b -> b.title().equals("月間宅トレ") && day.plusDays(3).equals(b.unlockedOn())));
        var empty = ExerciseAchievements.calculate(history, month.minusMonths(1), day.plusMonths(1));
        assertTrue(empty.training().homeBadges().isEmpty());
        assertTrue(empty.training().home().isEmpty());
    }
}
