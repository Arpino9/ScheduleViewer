namespace ScheduleViewer.Web.Models;

public sealed record MonthlyExerciseReport(int Year, int Month, int Visits, long Steps, double Km,
    double Kcal, ExerciseDay[] Days, ExerciseBadge[] Badges, TrainingSummary? Training = null);
public sealed record ExerciseDay(DateOnly Date, bool Gym, long Steps, double Km, double Kcal, MonthlySession[] Sessions);
public sealed record MonthlySession(string ExerciseType, string DisplayName, string Notes, bool Home = false, bool Gym = false);
public sealed record ExerciseBadge(string Title, string Unit, int Target, double Progress, DateOnly? UnlockedOn);

public sealed record TrainingSummary(ExerciseTotal[] Machines, decimal MachineKg, int HomeDays,
    ExerciseTotal[] Home, ExerciseBadge[] HomeBadges);
public sealed record ExerciseTotal(string Name, int Sessions, long Reps, decimal Kg);
