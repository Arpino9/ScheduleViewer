using Microsoft.AspNetCore.Components;
using Microsoft.AspNetCore.Components.Web;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Logging;
using ScheduleViewer.Web.Components;
using ScheduleViewer.Web.Models;
using ScheduleViewer.Web.Services;
using System.Net;

namespace ScheduleViewer.Web.Tests;

public sealed class AnimeAchievementTests
{
    private sealed class Handler : HttpMessageHandler
    {
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken token)
        {
            Assert.Equal("/api/anime/achievements", request.RequestUri!.AbsolutePath);
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.OK)
            {
                Content = new StringContent("""
                    {"summary":{"completed_count":0,"total_watched_episodes":1,"status_counts":{"見てる":1},"recent_completed":[]},
                     "works":[{"title":"作品","status":"見てる","watched_count":1,"registered_count":2,"progress":0.5,
                      "first_watched":"2026-12-01","last_watched":"2026-12-01","unlock_date":null,
                      "missing_episodes":[2],"title_image_url":"https://example.org/image","rarity":"bronze"}],
                     "achievements":[{"id":"works-10","name":"完走作品数","description":"10作品","unlocked":false,"unlock_date":null,"detail":"あと10作品"}]}
                    """)
            });
        }
    }

    [Fact]
    public async Task SnakeCaseReportRendersProgressAndMissingEpisode()
    {
        using var http = new HttpClient(new Handler()) { BaseAddress = new Uri("https://example.org") };
        var report = await new ScheduleViewerApiClient(http).GetAnimeAchievementsAsync();
        Assert.Equal(1, report.Summary.TotalWatchedEpisodes);
        Assert.Equal(1, report.Summary.StatusCounts["見てる"]);
        Assert.Equal("あと10作品", Assert.Single(report.Achievements).Detail);
        var work = Assert.Single(report.Works);
        Assert.Equal(new DateOnly(2026, 12, 1), work.FirstWatched);
        Assert.Null(work.UnlockDate);
        using var services = new ServiceCollection().AddLogging().BuildServiceProvider();
        await using var renderer = new HtmlRenderer(services, services.GetRequiredService<ILoggerFactory>());
        await renderer.Dispatcher.InvokeAsync(async () =>
        {
            var grid = await renderer.RenderComponentAsync<AnimeBadgeGrid>(
                ParameterView.FromDictionary(new Dictionary<string, object?> { ["Works"] = report.Works }));
            var html = WebUtility.HtmlDecode(grid.ToHtmlString());
            Assert.Contains("1/2話", html);
            Assert.Contains("bronze locked", html);
            Assert.Contains("https://example.org/image", html);
            var detail = await renderer.RenderComponentAsync<AnimeBadgeDetail>(
                ParameterView.FromDictionary(new Dictionary<string, object?> { ["Work"] = work }));
            var decoded = WebUtility.HtmlDecode(detail.ToHtmlString());
            Assert.Contains("第2話", decoded);
            Assert.Contains("ピクシブ百科事典", decoded);
            Assert.Contains("ニコニコ大百科", decoded);
        });
    }
}
