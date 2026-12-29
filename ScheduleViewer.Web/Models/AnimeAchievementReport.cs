namespace ScheduleViewer.Web.Models;

public sealed record AnimeAchievementReport(AnimeAchievementSummary Summary, AnimeWork[] Works, AnimeAward[] Achievements);
public sealed record AnimeAchievementSummary(int CompletedCount, int TotalWatchedEpisodes,
    Dictionary<string, int> StatusCounts, AnimeWork[] RecentCompleted);
public sealed record AnimeWork(string Title, string Status, int WatchedCount, int RegisteredCount, double Progress,
    DateOnly? FirstWatched, DateOnly? LastWatched, DateOnly? UnlockDate, int[] MissingEpisodes,
    string? TitleImageUrl, string Rarity);
public sealed record AnimeAward(string Id, string Name, string Description, bool Unlocked, DateOnly? UnlockDate, string Detail);
