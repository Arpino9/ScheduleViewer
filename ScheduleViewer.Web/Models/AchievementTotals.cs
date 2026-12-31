namespace ScheduleViewer.Web.Models;

public sealed record AnnualAnimeReport(int Year, int TotalEpisodes, int TotalWorks, AnimeWork[] Works);
public sealed record AchievementTotals(int? Anime, int? Books, int? Steam, long? Visits,
    long Unlocked, int Total, double Rate, Trophy[] Next, Trophy[] Badges, TrainingSummary? Training = null);
public sealed record Trophy(string Category, string Title, double Progress, int Target, string Unit, DateOnly? Date);
