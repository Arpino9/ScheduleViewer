package com.scheduleviewer.api.service;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.scheduleviewer.domain.entity.CalendarEventsEntity;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class AnimeAchievementService {
    public record Result(Summary summary, List<Work> works, List<Achievement> achievements) {}
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Summary(int completedCount, int totalWatchedEpisodes, Map<String, Integer> statusCounts,
                          List<Work> recentCompleted) {}
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Work(String title, String status, int watchedCount, int registeredCount, double progress,
                       @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate firstWatched,
                       @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate lastWatched,
                       @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate unlockDate,
                       List<Integer> missingEpisodes, String titleImageUrl, String rarity) {}
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Achievement(String id, String name, String description, boolean unlocked,
                              @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate unlockDate, String detail,
                              @com.fasterxml.jackson.annotation.JsonIgnore int target,
                              @com.fasterxml.jackson.annotation.JsonIgnore int progress,
                              @com.fasterxml.jackson.annotation.JsonIgnore String unit) {
        Achievement(String id, String name, String description, boolean unlocked, LocalDate date, String detail) {
            this(id, name, description, unlocked, date, detail, 1, 1, "");
        }
    }

    private static final Pattern EPISODE = Pattern.compile("^(.+?)第([0-9]{1,8})話$");

    private static String key(String title) {
        return Normalizer.normalize(title, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("[\\s\\p{Z}_]+", "");
    }

    private static void add(Map<String, Series> series, String name, CalendarEventsEntity event) {
        if (name == null) return;
        var match = EPISODE.matcher(key(name));
        if (!match.matches()) return;
        String title = name.substring(0, name.lastIndexOf('第')).strip().replaceFirst("[_＿]+$", "").strip();
        var item = series.computeIfAbsent(match.group(1), k -> new Series(title));
        int number = Integer.parseInt(match.group(2));
        if (event == null) item.registered.add(number);
        else item.watch(number, event);
    }

    private static class Series {
        final String title;
        final Set<Integer> registered = new TreeSet<>();
        final Map<Integer, LocalDate> firstViews = new HashMap<>();
        final List<View> views = new ArrayList<>();
        LocalDate last;
        LocalDate replay;

        Series(String title) { this.title = title; }

        void watch(int number, CalendarEventsEntity event) {
            var date = event.getStartDate().toLocalDate();
            views.add(new View(number, date, event.getDescription()));
            var previous = firstViews.get(number);
            if (previous != null) {
                var second = Collections.max(List.of(previous, date));
                if (replay == null || second.isBefore(replay)) replay = second;
            }
            if (previous == null || date.isBefore(previous)) firstViews.put(number, date);
            if (last == null || date.isAfter(last)) last = date;
        }

        LocalDate unlockDate() {
            return !registered.isEmpty() && firstViews.keySet().containsAll(registered)
                    ? registered.stream().map(firstViews::get).max(LocalDate::compareTo).orElseThrow() : null;
        }

        Work result(LocalDate today, String image) {
            var missing = registered.stream().filter(n -> !firstViews.containsKey(n)).toList();
            int total = registered.size();
            int count = total == 0 ? firstViews.size() : total - missing.size();
            var first = firstViews.values().stream().min(LocalDate::compareTo).orElse(null);
            var unlock = unlockDate();
            String status = total == 0 ? "判定不能" : unlock != null ? "見た" : last == null ? "見たい"
                    : last.isBefore(today.minusYears(1)) ? "視聴中止"
                    : last.isBefore(today.minusMonths(3)) ? "一時中断" : "見てる";
            String rarity = total >= 50 ? "platinum" : total >= 27 ? "gold" : total >= 14 ? "silver" : "bronze";
            return new Work(title, status, count, total, total == 0 ? 0 : (double) count / total,
                    first, last, unlock, missing, image, rarity);
        }
    }

    private record View(int number, LocalDate date, String description) {}
    private record History(Map<String, Series> series, Map<String, String> covers) {}

    private History history(Collection<String> episodes, Map<String, String> images, List<CalendarEventsEntity> events) {
        var series = new TreeMap<String, Series>();
        episodes.forEach(name -> add(series, name, null));
        events.forEach(e -> add(series, e.getTitle(), e));
        var covers = new HashMap<String, String>();
        images.forEach((title, url) -> covers.put(key(title), url));
        return new History(series, covers);
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Monthly(int year, int month, int totalEpisodes, int totalWorks, List<MonthlyWork> works) {}
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record MonthlyWork(String title, String titleImageUrl, List<Episode> episodes,
                              int episodeCount, boolean completedInMonth) {}
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Episode(int number, String subtitle, @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate watchedDate) {}

    private static final Pattern SUBTITLE = Pattern.compile("【サブタイトル】(.*?)(?=【[^】\\r\\n]+】|$)", Pattern.DOTALL);

    private static String subtitle(String description) {
        if (description == null) return "";
        var match = SUBTITLE.matcher(description);
        return match.find() ? match.group(1).strip() : "";
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Annual(int year, int totalEpisodes, int totalWorks, List<Work> works) {}

    public Annual annual(Collection<String> episodes, Map<String, String> images,
                         List<CalendarEventsEntity> events, int year, LocalDate today) {
        var history = history(episodes, images, events);
        int views = history.series.values().stream().mapToInt(s ->
                (int) s.views.stream().filter(v -> v.date.getYear() == year).count()).sum();
        var completed = history.series.entrySet().stream()
                .map(e -> e.getValue().result(today, history.covers.get(e.getKey())))
                .filter(w -> w.unlockDate != null && w.unlockDate.getYear() == year)
                .sorted(Comparator.comparing(Work::unlockDate).reversed()).toList();
        return new Annual(year, views, completed.size(), completed);
    }

    public Monthly monthly(Collection<String> episodes, Map<String, String> images,
                           List<CalendarEventsEntity> events, YearMonth requested, LocalDate today) {
        var history = history(episodes, images, events);
        var month = requested != null ? requested : history.series.values().stream()
                .map(s -> s.last).filter(Objects::nonNull).max(LocalDate::compareTo)
                .map(YearMonth::from).orElse(YearMonth.from(today));
        var works = new ArrayList<MonthlyWork>();
        history.series.forEach((id, item) -> {
            var rows = item.views.stream().filter(v -> month.equals(YearMonth.from(v.date)))
                    .sorted(Comparator.comparing(View::date).thenComparingInt(View::number))
                    .map(v -> new Episode(v.number, subtitle(v.description), v.date)).toList();
            if (rows.isEmpty()) return;
            var unlock = item.unlockDate();
            works.add(new MonthlyWork(item.title, history.covers.get(id), rows, rows.size(),
                    unlock != null && month.equals(YearMonth.from(unlock))));
        });
        works.sort(Comparator.comparingInt(MonthlyWork::episodeCount).reversed());
        return new Monthly(month.getYear(), month.getMonthValue(),
                works.stream().mapToInt(MonthlyWork::episodeCount).sum(), works.size(), works);
    }

    public Result calculate(Collection<String> episodes, Map<String, String> images,
                            List<CalendarEventsEntity> events, LocalDate today) {
        var history = history(episodes, images, events);
        var series = history.series;
        var covers = history.covers;
        var works = new ArrayList<Work>();
        var awards = new ArrayList<Achievement>();
        var counts = new LinkedHashMap<String, Integer>();
        for (String status : List.of("見た", "見てる", "見たい", "一時中断", "視聴中止", "判定不能"))
            counts.put(status, 0);
        series.forEach((id, item) -> {
            var work = item.result(today, covers.get(id));
            works.add(work);
            counts.merge(work.status, 1, Integer::sum);
            if (work.unlockDate != null) {
                var start = item.registered.stream().map(item.firstViews::get).min(LocalDate::compareTo).orElseThrow();
                if (work.registeredCount >= 12 && work.unlockDate.isBefore(start.plusDays(3)))
                    awards.add(new Achievement("binge-" + id, "一気見", "3日以内に12話以上を完走", true, work.unlockDate, work.title));
                if (work.registeredCount > 50)
                    awards.add(new Achievement("long-" + id, "長編制覇", work.registeredCount + "話を完走", true, work.unlockDate, work.title));
            }
            if (item.replay != null)
                awards.add(new Achievement("replay-" + id, "再視聴", "同じ話を2回以上視聴", true, item.replay, work.title));
        });

        works.sort(Comparator.comparing(Work::lastWatched, Comparator.nullsLast(Comparator.reverseOrder())));
        var completed = works.stream().filter(w -> w.unlockDate != null)
                .sorted(Comparator.comparing(Work::unlockDate).reversed()).toList();
        var views = series.values().stream().flatMap(s -> s.firstViews.values().stream()).sorted().toList();
        var dates = completed.stream().map(Work::unlockDate).sorted().toList();
        milestones(awards, views, "episodes", "累計話数", "話", 100, 500, 1000);
        milestones(awards, dates, "works", "完走作品数", "作品", 10, 25, 50);
        var years = dates.stream().collect(Collectors.groupingBy(LocalDate::getYear, TreeMap::new, Collectors.toList()));
        int best = years.values().stream().mapToInt(List::size).max().orElse(0);
        years.forEach((year, list) -> awards.add(new Achievement("year-" + year, "年間完走", year + "年",
                true, list.getLast(), list.size() + "作品" + (list.size() == best ? "（最多）" : ""))));
        return new Result(new Summary(dates.size(), views.size(), counts, completed.stream().limit(3).toList()), works, awards);
    }

    private static void milestones(List<Achievement> awards, List<LocalDate> dates, String id,
                                   String name, String unit, int... targets) {
        for (int target : targets) {
            boolean reached = dates.size() >= target;
            awards.add(new Achievement(id + "-" + target, name, target + unit, reached,
                    reached ? dates.get(target - 1) : null, reached ? "達成" : "あと" + (target - dates.size()) + unit,
                    target, Math.min(target, dates.size()), unit));
        }
    }
}
