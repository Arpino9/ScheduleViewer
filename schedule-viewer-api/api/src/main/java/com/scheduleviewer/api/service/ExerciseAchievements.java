package com.scheduleviewer.api.service;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.scheduleviewer.domain.entity.ExerciseEntity;
import com.scheduleviewer.infrastructure.google.health.GoogleHealthApiService.ExerciseHistory;

import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

public final class ExerciseAchievements {
    private static final int[] HOME_DAYS = {10, 30, 100};
    private static final int[] TONNES = {10, 50, 100};
    private static final int[] VISITS = {1, 10, 25, 50, 100};
    private static final int[] MONTHLY = {4, 8, 12};
    private static final int[] ANNUAL = {25, 50, 100};
    private static final int[] KM = {10, 50, 100, 250, 500};
    private static final int[] STEPS = {100000, 500000, 1000000};
    private static final int[] REPS = {100, 500, 1000};
    private static final int[] WEEKS = {4, 8, 12};
    private static final int[] KCAL = {1000, 5000, 10000};

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Monthly(int year, int month, long visits, long steps, double km, double kcal,
                          List<Day> days, List<Badge> badges, Training training) {}
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Training(List<ExerciseTotal> machines, BigDecimal machineKg, int homeDays,
                           List<ExerciseTotal> home, List<Badge> homeBadges) {}
    public record ExerciseTotal(String name, int sessions, long reps, BigDecimal kg) {
        ExerciseTotal plus(ExerciseTotal other) {
            return new ExerciseTotal(name, sessions + other.sessions, reps + other.reps, kg.add(other.kg));
        }
    }
    public record Day(@JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate date, boolean gym,
                      long steps, double km, double kcal, List<ExerciseEntityView> sessions) {}
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record ExerciseEntityView(String exerciseType, String displayName, String notes, boolean home, boolean gym) {}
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
            emit(badges, "", true);
        }
        void emit(List<Badge> badges, String prefix, boolean includeProgress) {
            for (int target : targets) {
                var date = dates.get(target);
                if (includeProgress || date != null)
                    badges.add(new Badge(prefix + title, unit, target, date == null ? current : target, date));
            }
        }
    }

    private static class Strength {
        final Map<String, Counter> machines = new LinkedHashMap<>();
        final Map<String, Counter> home = new LinkedHashMap<>();
        final Map<String, ExerciseTotal> totals = new LinkedHashMap<>();
        final Counter weight = new Counter("マシン総重量", "トン", TONNES);
        final Counter days = new Counter("宅トレ累計", "日", HOME_DAYS);
        final Map<YearMonth, Counter> monthly = new TreeMap<>();
        BigDecimal kg = BigDecimal.ZERO;
        int selectedDays;

        Strength() {
            for (String name : StrengthNotes.HOME) home.put(name, new Counter(name, "回", REPS));
        }

        ExerciseEntityView session(ExerciseEntity e, LocalDate date, boolean selected, boolean throughPeriod) {
            boolean atHome = false, gym = false;
            if ("STRENGTH_TRAINING".equals(e.exerciseType())) {
                var loads = StrengthNotes.parse(e.displayName(), e.notes());
                gym = loads.isEmpty(); // 種目未記入の既存ジム記録も維持する。
                for (var entry : loads.entrySet()) {
                    var name = entry.getKey();
                    var load = entry.getValue();
                    if (home.containsKey(name)) {
                        atHome = true;
                        if (throughPeriod) home.get(name).add(date, load.reps());
                    } else {
                        gym = true;
                        machines.computeIfAbsent(name, key -> new Counter(key, "回", REPS)).add(date, load.reps());
                        kg = kg.add(load.kg());
                        weight.set(date, kg.movePointLeft(3).doubleValue());
                    }
                    if (selected) totals.merge(name, new ExerciseTotal(name, 1, load.reps(), load.kg()), ExerciseTotal::plus);
                }
            }
            return new ExerciseEntityView(e.exerciseType(), e.displayName(), e.notes(), atHome, gym);
        }

        void homeDay(LocalDate date, boolean selected) {
            days.add(date, 1);
            if (selected) {
                selectedDays++;
                monthly.computeIfAbsent(YearMonth.from(date), key -> new Counter("月間宅トレ", "日", MONTHLY)).add(date, 1);
            }
        }

        Training report(YearMonth month, Integer year, LocalDate today) {
            var gymRows = totals.values().stream().filter(t -> !home.containsKey(t.name)).toList();
            var homeRows = home.keySet().stream().map(totals::get).filter(Objects::nonNull).toList();
            var badges = new ArrayList<Badge>();
            boolean all = month == null && year == null;
            if (all || selectedDays > 0) {
                if (all) monthly.putIfAbsent(YearMonth.from(today), new Counter("月間宅トレ", "日", MONTHLY));
                monthly.forEach((period, counter) -> counter.emit(badges,
                        month != null ? "" : period.getYear() + "年" + period.getMonthValue() + "月 ",
                        month != null || period.equals(YearMonth.from(today))));
                days.emit(badges);
                home.values().forEach(c -> c.emit(badges));
                if (!all) {
                    badges.removeIf(b -> b.unlockedOn != null && (month != null
                            ? !YearMonth.from(b.unlockedOn).equals(month) : b.unlockedOn.getYear() != year));
                }
            }
            return new Training(gymRows, gymRows.stream().map(ExerciseTotal::kg).reduce(BigDecimal.ZERO, BigDecimal::add),
                    selectedDays, homeRows, badges);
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
        var annual = new TreeMap<Integer, Counter>();
        boolean all = month == null && year == null;
        var currentMonth = YearMonth.from(today);
        if (month != null || all)
            monthly.put(all ? currentMonth : month, new Counter("月間ジム", "回", MONTHLY));
        if (year != null || all)
            annual.put(all ? today.getYear() : year, new Counter("年間ジム", "回", ANNUAL));
        var weeks = new Counter("連続ジム", "週", WEEKS);
        var distance = new Counter("歩行距離", "km", KM);
        var steps = new Counter("累計歩数", "歩", STEPS);
        var calories = new Counter("運動消費", "kcal", KCAL);
        var strength = new Strength();
        var days = new ArrayList<Day>();
        LocalDate lastWeek = null;
        long totalMm = 0;
        for (var date : dates) {
            if (date.isAfter(today)) break;
            boolean selected = month != null ? YearMonth.from(date).equals(month) : year == null || year == date.getYear();
            var records = sessions.getOrDefault(date, List.of());
            boolean throughPeriod = month != null ? !YearMonth.from(date).isAfter(month) : year == null || date.getYear() <= year;
            var views = records.stream().map(e -> strength.session(e, date, selected, throughPeriod)).toList();
            boolean gym = views.stream().anyMatch(ExerciseEntityView::gym);
            if (throughPeriod && views.stream().anyMatch(ExerciseEntityView::home)) strength.homeDay(date, selected);
            double kcal = records.stream().map(ExerciseEntity::caloriesKcal).filter(Objects::nonNull).mapToDouble(Double::doubleValue).sum();
            if (gym) {
                visits.add(date, 1);
                if (selected) monthly.computeIfAbsent(YearMonth.from(date),
                        key -> new Counter("月間ジム", "回", MONTHLY)).add(date, 1);
                // 月表示でも年の初めから数え、年間目標の解除月を判定する。
                annual.computeIfAbsent(date.getYear(), key -> new Counter("年間ジム", "回", ANNUAL)).add(date, 1);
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
            if (selected) days.add(new Day(date, gym, count, mm / 1_000_000d, kcal, views));
        }
        if (lastWeek != null && lastWeek.isBefore(monday(today).minusWeeks(1))) weeks.current = 0;
        var badges = new ArrayList<Badge>();
        var other = new ArrayList<Badge>();
        if (month != null) monthly.get(month).emit(badges);
        else monthly.forEach((period, counter) -> counter.emit(other,
                period.getYear() + "年" + period.getMonthValue() + "月 ", all && period.equals(currentMonth)));

        if (year != null) annual.get(year).emit(badges);
        else annual.forEach((period, counter) -> counter.emit(other,
                all ? period + "年 " : "", all && period == today.getYear()));

        for (var counter : List.of(visits, weeks, distance, steps, calories)) counter.emit(other);
        strength.weight.emit(other);
        strength.machines.values().forEach(c -> c.emit(other));
        // 期間目標を先頭に固定し、それ以外は期間内の解除分だけを新しい順に並べる。
        if (!all) {
            other.removeIf(b -> b.unlockedOn == null || (month != null
                    ? !month.equals(YearMonth.from(b.unlockedOn)) : b.unlockedOn.getYear() != year));
            other.sort(Comparator.comparing(Badge::unlockedOn).reversed());
        }
        badges.addAll(other);
        Collections.reverse(days);
        return new Monthly(month != null ? month.getYear() : year == null ? 0 : year,
                month == null ? 0 : month.getMonthValue(), days.stream().filter(Day::gym).count(),
                days.stream().mapToLong(Day::steps).sum(), days.stream().mapToDouble(Day::km).sum(),
                days.stream().mapToDouble(Day::kcal).sum(), days, badges, strength.report(month, year, today));
    }
}
