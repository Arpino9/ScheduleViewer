namespace ScheduleViewer.Web.Models;

public sealed record MonthlySteamReport(int Year, int Month, int TotalAchievements, SteamUnlock[] Achievements);
public sealed record SteamUnlock(string Title, string? AchievementName, string? IconUrl, DateOnly UnlockedDate);
