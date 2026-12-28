namespace ScheduleViewer.Web.Models;

internal sealed class AnimeApiDto
{
    public DateOnly? AirDate { get; set; }
    public string Title { get; set; } = string.Empty;
    public string SeasonName { get; set; } = string.Empty;
    public string SeasonYear { get; set; } = string.Empty;
    public string OfficialSiteUrl { get; set; } = string.Empty;
    public string WikipediaUrl { get; set; } = string.Empty;
    public string EpisodesCount { get; set; } = string.Empty;
    public string Cast { get; set; } = string.Empty;
    public string Thumbnail { get; set; } = string.Empty;
}
