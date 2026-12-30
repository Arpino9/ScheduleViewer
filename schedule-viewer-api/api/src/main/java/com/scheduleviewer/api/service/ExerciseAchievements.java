package com.scheduleviewer.api.service;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.scheduleviewer.domain.entity.ExerciseEntity;
import com.scheduleviewer.infrastructure.google.health.GoogleHealthApiService.ExerciseHistory;

import java.text.Normalizer;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.regex.Pattern;

public final class ExerciseAchievements {
    private static final int[] VISITS = {1, 10, 25, 50, 100};
    private static final int[] MONTHLY = {4, 8, 12};
    private static final int[] KM = {10, 50, 100, 250, 500};
    private static final int[] STEPS = {100000, 500000, 1000000};
    private static final int[] REPS = {100, 500, 1000};
    private static final int[] WEEKS = {4, 8, 12};
    private static final int[] KCAL = {1000, 5000, 10000};

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Monthly(int year, int month, long visits, long steps, double km, double kcal,
                          List<Day> days, List<Badge> badges) {}
    public record Day(@JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate date, boolean gym,
                      long steps, double km, double kcal, List<ExerciseEntityView> sessions) {}
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record ExerciseEntityView(String exerciseType, String displayName, String notes) {}
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Badge(String title, String unit, int target, double progress,
                        @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate unlockedOn) {}

    private static class Counter {
        final String title, unit;
        final int[] targets;
        final Map<Integer, LocalDate> dates = new HashMap<>();
        double current;
        Counter(String title, String unit, int[] targets) {
            this.title = title;
            this.unit = unit;
            this.targets = targets;
        }
        void add(LocalDate date, double amount) {
            set(date, current + amount);
        }
        void set(LocalDate date, double value) {
            current = value;
            for (int target : targets)
                if (current >= target) dates.putIfAbsent(target, date);
        }
        void emit(List<Badge> badges) {
            for (int target : targets)
                badges.add(new Badge(title, unit, target, dates.containsKey(target) ? target : current, dates.get(target)));
        }
    }

    private static final Pattern SET = Pattern.compile(
            "(?i)(?:\\d+(?:\\.\\d+)?\\s*kg\\s*[×x*]?\\s*)?(\\d{1,5})\\s*回(?:\\s*[×x*]\\s*(\\d{1,3})\\s*セット)?");
    private static void countReps(String notes, LocalDate date, Map<String, Counter> machines) {
        String name = "";
        for (String line : Normalizer.normalize(notes, Normalizer.Form.NFKC).split("(?i)<br\\s*/?>|\\R|、|,|/")) {
            line = line.strip().replaceFirst("^[・#]?\\d++(?![.\\d]*\\s*(?i:kg|回))[.:)\\s-]*", "");
            var match = SET.matcher(line);
            if (!match.find()) {
                if (!line.isBlank()) name = line;
                continue;
            }
            String prefix = line.substring(0, match.start()).strip().replaceFirst("[:\\s]+$", "");
            if (!prefix.isBlank()) name = prefix;
            if (name.isBlank()) continue;
            do {
                int sets = match.group(2) == null ? 1 : Integer.parseInt(match.group(2));
                machines.computeIfAbsent(name, key -> new Counter(key, "回", REPS))
                        .add(date, Integer.parseInt(match.group(1)) * sets);
            } while (match.find());
        }
    }

    private static LocalDate monday(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    public static Monthly calculate(ExerciseHistory history, YearMonth month, LocalDate today) {
        return aggregate(history, month, null, today);
    }

    // 年間・全期間でも累計バッジの初回解除日は全履歴から求める。
    public static Monthly aggregate(ExerciseHistory history, YearMonth month, Integer year, LocalDate today) {
        var sessions = new TreeMap<LocalDate, List<ExerciseEntity>>();
        for (var e : history.sessions())
            sessions.computeIfAbsent(e.startTime().toLocalDate(), key -> new ArrayList<>()).add(e);
        var dates = new TreeSet<>(sessions.keySet());
        dates.addAll(history.steps().keySet());
        dates.addAll(history.distanceMm().keySet());

        var visits = new Counter("ジム累計", "回", VISITS);
        var monthly = new TreeMap<YearMonth, Counter>();
        monthly.put(month == null ? YearMonth.from(today) : month, new Counter("月間ジム", "回", MONTHLY));
        var weeks = new Counter("連続ジム", "週", WEEKS);
        var distance = new Counter("歩行距離", "km", KM);
        var steps = new Counter("累計歩数", "歩", STEPS);
        var calories = new Counter("運動消費", "kcal", KCAL);
        var machines = new LinkedHashMap<String, Counter>();
        var days = new ArrayList<Day>();
        LocalDate lastWeek = null;
        long totalMm = 0;
        for (var date : dates) {
            if (date.isAfter(today)) break;
            boolean selected = month != null ? YearMonth.from(date).equals(month) : year == null || year == date.getYear();
            var records = sessions.getOrDefault(date, List.of());
            boolean gym = false;
            double kcal = 0;
            for (var e : records) {
                if (e.caloriesKcal() != null) kcal += e.caloriesKcal();
                if ("STRENGTH_TRAINING".equals(e.exerciseType())) {
                    gym = true;
                    countReps(e.notes(), date, machines);
                }
            }
            if (gym) {
                visits.add(date, 1);
                if (selected) monthly.computeIfAbsent(YearMonth.from(date),
                        key -> new Counter("月間ジム", "回", MONTHLY)).add(date, 1);
                var week = monday(date);
                if (!week.equals(lastWeek)) {
                    if (!week.minusWeeks(1).equals(lastWeek)) weeks.current = 0;
                    weeks.add(date, 1);
                    lastWeek = week;
                }
            }
            long count = history.steps().getOrDefault(date, 0L);
            long mm = history.distanceMm().getOrDefault(date, 0L);
            steps.add(date, count);
            totalMm += mm;
            distance.set(date, totalMm / 1_000_000d);
            calories.add(date, kcal);
            if (selected) days.add(new Day(date, gym, count, mm / 1_000_000d, kcal,
                    records.stream().map(e -> new ExerciseEntityView(e.exerciseType(), e.displayName(), e.notes())).toList()));
        }
        if (lastWeek != null && lastWeek.isBefore(monday(today).minusWeeks(1))) weeks.current = 0;
        var badges = new ArrayList<Badge>();
        monthly.forEach((period, counter) -> {
            var rows = new ArrayList<Badge>();
            counter.emit(rows);
            for (var badge : rows) {
                if (month != null) badges.add(badge);
                else if (badge.unlockedOn != null || period.equals(YearMonth.from(today)))
                    badges.add(new Badge(period.getYear() + "年" + period.getMonthValue() + "月 " + badge.title,
                            badge.unit, badge.target, badge.progress, badge.unlockedOn));
            }
        });
        for (var counter : List.of(visits, weeks, distance, steps, calories)) counter.emit(badges);
        machines.values().forEach(c -> c.emit(badges));
        if (year != null) {
            badges.removeIf(b -> b.unlockedOn == null || b.unlockedOn.getYear() != year);
            badges.sort(Comparator.comparing(Badge::unlockedOn).reversed());
        }
        Collections.reverse(days);
        return new Monthly(month != null ? month.getYear() : year == null ? 0 : year,
                month == null ? 0 : month.getMonthValue(), days.stream().filter(Day::gym).count(),
                days.stream().mapToLong(Day::steps).sum(), days.stream().mapToDouble(Day::km).sum(),
                days.stream().mapToDouble(Day::kcal).sum(), days, badges);
    }
}
