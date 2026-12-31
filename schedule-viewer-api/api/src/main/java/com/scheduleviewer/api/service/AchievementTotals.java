package com.scheduleviewer.api.service;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.scheduleviewer.infrastructure.google.GoogleAuthService;
import com.scheduleviewer.infrastructure.google.calendar.CalendarService;
import com.scheduleviewer.infrastructure.google.health.GoogleHealthApiService;
import com.scheduleviewer.infrastructure.google.health.GoogleHealthApiService.ExerciseHistory;
import com.scheduleviewer.infrastructure.google.spreadsheet.SpreadsheetService;
import org.springframework.stereotype.Service;

import java.time.*;
import java.util.*;

@Service
public class AchievementTotals {
    public record Badge(String category, String title, double progress, int target, String unit,
                        @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate date) {
        double ratio() { return progress / target; }
        double remaining() { return target - progress; }
    }
    public record Report(Integer anime, Integer books, Integer steam, Long visits, long unlocked,
                         int total, double rate, List<Badge> next, List<Badge> badges, ExerciseAchievements.Training training) {}

    private final GoogleAuthService auth;
    private final CalendarService calendar;
    private final SpreadsheetService sheets;
    private final GoogleHealthApiService health;
    private final AnimeAchievementService anime;
    private Cache cache;

    private record Cache(LocalDate day, Instant expires, boolean calendar, boolean sheets,
                         ExerciseHistory history, Report report) {}

    public AchievementTotals(GoogleAuthService auth, CalendarService calendar, SpreadsheetService sheets,
                             GoogleHealthApiService health, AnimeAchievementService anime) {
        this.auth = auth;
        this.calendar = calendar;
        this.sheets = sheets;
        this.health = health;
        this.anime = anime;
    }

    public synchronized Report get() {
        boolean ready = auth.hasToken("token_Calendar") && calendar.isInitialized();
        boolean media = ready && auth.hasToken("token_Sheets");
        // Health側で認証確認済みのキャッシュを使い、運動の編集・再認証後は集計も更新する。
        ExerciseHistory history = null;
        try {
            history = health.getExerciseHistory();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (Exception unavailable) {
            // 他のカテゴリは表示し、取得できない運動は分母からも除外する。
        }
        var today = LocalDate.now(ZoneId.of("Asia/Tokyo"));
        if (cache != null && cache.day.equals(today) && Instant.now().isBefore(cache.expires)
                && ready == cache.calendar && media == cache.sheets && history == cache.history)
            return cache.report;

        var badges = new ArrayList<Badge>();
        Integer works = null, books = null, steam = null;
        Long visits = null;
        ExerciseAchievements.Training training = null;
        if (ready) {
            var readings = calendar.findAllBooks();
            books = readings.size();
            for (var event : readings)
                badges.add(new Badge("本", event.getTitle(), 1, 1, "", event.getStartDate().toLocalDate()));
        }
        if (media) {
            var episodes = sheets.episodeNames();
            if (!episodes.isEmpty()) {
                var result = anime.calculate(episodes, Map.of(), calendar.findAllAnime(), today);
                works = result.summary().completedCount();
                for (var work : result.works())
                    if (work.registeredCount() > 0)
                        badges.add(new Badge("アニメ", work.title(), work.watchedCount(),
                                work.registeredCount(), "話", work.unlockDate()));
                for (var award : result.achievements()) {
                    var label = award.name() + " " + award.description();
                    if (award.unit().isEmpty()) label += " · " + award.detail();
                    badges.add(new Badge("アニメ", label, award.progress(), award.target(), award.unit(), award.unlockDate()));
                }
            }
            var games = new SteamRecords(calendar, sheets).report(null, null, false);
            steam = games.totalAchievements();
            for (var item : games.achievements())
                badges.add(new Badge("Steam", item.title() + (item.achievementName() == null ? "" : " · " + item.achievementName()),
                        1, 1, "", item.unlockedDate()));
        }
        if (history != null) {
            var exercise = ExerciseAchievements.aggregate(history, null, null, today);
            visits = exercise.visits();
            training = exercise.training();
            for (var b : training.homeBadges())
                badges.add(new Badge("運動", "宅トレ · " + b.title() + " " + b.target() + b.unit(),
                        b.progress(), b.target(), b.unit(), b.unlockedOn()));
            for (var b : exercise.badges())
                badges.add(new Badge("運動", b.title() + " " + b.target() + b.unit(),
                        b.progress(), b.target(), b.unit(), b.unlockedOn()));
        }
        badges.sort(Comparator.comparing(Badge::date, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(Comparator.comparingDouble(Badge::ratio).reversed())
                .thenComparingDouble(Badge::remaining));
        long unlocked = badges.stream().filter(b -> b.date != null).count();
        var next = badges.stream().filter(b -> b.date == null && b.progress > 0).limit(5).toList();
        var report = new Report(works, books, steam, visits, unlocked, badges.size(),
                badges.isEmpty() ? 0 : (double) unlocked / badges.size(), next, List.copyOf(badges), training);
        cache = new Cache(today, Instant.now().plusSeconds(300), ready, media, history, report);
        return report;
    }
}
