namespace ScheduleViewer.Web.Models;

public sealed record MonthlyAnimeReport(int Year, int Month, int TotalEpisodes, int TotalWorks, MonthlyAnimeWork[] Works);
public sealed record MonthlyAnimeWork(string Title, string? TitleImageUrl, MonthlyEpisode[] Episodes,
    int EpisodeCount, bool CompletedInMonth);
public sealed record MonthlyEpisode(int Number, string? Subtitle, DateOnly WatchedDate);
