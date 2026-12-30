namespace ScheduleViewer.Web.Models;

public sealed record MonthlyExerciseReport(int Year, int Month, int Visits, long Steps, double Km,
    double Kcal, ExerciseDay[] Days, ExerciseBadge[] Badges);
public sealed record ExerciseDay(DateOnly Date, bool Gym, long Steps, double Km, double Kcal, MonthlySession[] Sessions);
public sealed record MonthlySession(string ExerciseType, string DisplayName, string Notes);
public sealed record ExerciseBadge(string Title, string Unit, int Target, double Progress, DateOnly? UnlockedOn);
