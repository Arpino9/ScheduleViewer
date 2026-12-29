using Microsoft.AspNetCore.Components.Web;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Logging;
using ScheduleViewer.Web.Components;
using ScheduleViewer.Web.Services;
using System.Net;

namespace ScheduleViewer.Web.Tests;

public sealed class MonthlyAchievementTests
{
    private sealed class Handler(string query, string json) : HttpMessageHandler
    {
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken token)
        {
            Assert.Equal("/api/anime/monthly" + query, request.RequestUri!.PathAndQuery);
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.OK) { Content = new StringContent(json) });
        }
    }

    private const string December = """
        {"year":2026,"month":12,"total_episodes":2,"total_works":1,"works":[
          {"title":"バカとテストと召喚獣","title_image_url":"cover.jpg","episode_count":2,"completed_in_month":true,
           "episodes":[{"number":12,"subtitle":"","watched_date":"2026-12-29"},
                       {"number":13,"subtitle":"最終回","watched_date":"2026-12-29"}]}]}
        """;

    [Fact]
    public async Task RequestedMonthUsesSnakeCaseContract()
    {
        using var http = new HttpClient(new Handler("?year=2026&month=12", December)) { BaseAddress = new Uri("https://example.org") };
        var report = await new ScheduleViewerApiClient(http).GetMonthlyAnimeAsync(new DateOnly(2026, 12, 1));
        var work = Assert.Single(report.Works);
        Assert.True(work.CompletedInMonth);
        Assert.Equal(2, work.EpisodeCount);
        Assert.Equal(new DateOnly(2026, 12, 29), work.Episodes[1].WatchedDate);
    }

    private static async Task<string> RenderAsync(string json)
    {
        using var http = new HttpClient(new Handler("", json)) { BaseAddress = new Uri("https://example.org") };
        using var services = new ServiceCollection().AddLogging().AddSingleton(new ScheduleViewerApiClient(http)).BuildServiceProvider();
        await using var renderer = new HtmlRenderer(services, services.GetRequiredService<ILoggerFactory>());
        return await renderer.Dispatcher.InvokeAsync(async () =>
        {
            var result = await renderer.RenderComponentAsync<MonthlyAchievements>();
            return WebUtility.HtmlDecode(result.ToHtmlString());
        });
    }

    [Fact]
    public async Task LatestMonthRendersEpisodesAndCompletion()
    {
        var html = await RenderAsync(December);
        foreach (var label in new[] { "アニメ", "本", "Steam", "2026-12", "2話 · 1作品", "cover.jpg",
            "バカとテストと召喚獣", "完走", "第12話", "第13話", "最終回", "12/29" })
            Assert.Contains(label, html);
    }

    [Fact]
    public async Task EmptyMonthRendersWithoutError()
    {
        var html = await RenderAsync("""{"year":2026,"month":1,"total_episodes":0,"total_works":0,"works":[]}""");
        Assert.Contains("この月の視聴記録はありません", html);
        Assert.Contains("0話 · 0作品", html);
    }
}
