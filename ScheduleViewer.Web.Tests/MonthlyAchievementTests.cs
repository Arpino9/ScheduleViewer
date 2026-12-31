using Microsoft.AspNetCore.Components.Web;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Logging;
using ScheduleViewer.Web.Components;
using ScheduleViewer.Web.Services;
using System.Net;

namespace ScheduleViewer.Web.Tests;

public sealed class MonthlyAchievementTests
{
    private sealed class Handler(string query, string json, string path = "anime/monthly") : HttpMessageHandler
    {
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken token)
        {
            Assert.Equal("/api/" + path + query, request.RequestUri!.PathAndQuery);
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.OK) { Content = new StringContent(json) });
        }
    }

    private const string December = """
        {"year":2026,"month":12,"total_episodes":2,"total_works":1,"works":[
          {"title":"バカとテストと召喚獣","title_image_url":"cover.jpg","episode_count":2,"completed_in_month":true,
           "episodes":[{"number":12,"subtitle":"","watched_date":"2026-12-29"},
                       {"number":13,"subtitle":"最終回","watched_date":"2026-12-29"}]}]}
        """;

    private static async Task<string> RenderPeriodAsync<T>(string path, string json, Dictionary<string, object?> parameters)
        where T : Microsoft.AspNetCore.Components.IComponent
    {
        using var http = new HttpClient(new Handler("", json, path)) { BaseAddress = new Uri("https://example.org") };
        using var services = new ServiceCollection().AddLogging().AddSingleton(new ScheduleViewerApiClient(http)).BuildServiceProvider();
        await using var renderer = new HtmlRenderer(services, services.GetRequiredService<ILoggerFactory>());
        return await renderer.Dispatcher.InvokeAsync(async () =>
        {
            var result = await renderer.RenderComponentAsync<T>(Microsoft.AspNetCore.Components.ParameterView.FromDictionary(parameters));
            return WebUtility.HtmlDecode(result.ToHtmlString());
        });
    }

    [Fact]
    public async Task AnnualCompletionShowsDatesAndEmptyYears()
    {
        var html = await RenderPeriodAsync<AnnualPanel>("anime/annual?year=2026", """
            {"year":2026,"total_episodes":16,"total_works":1,"works":[
              {"title":"キルミーベイベー","registered_count":13,"unlock_date":"2026-02-01"}]}
            """, new() { ["Year"] = 2026, ["Category"] = "アニメ" });
        Assert.Contains("完走 1作品 · 視聴 16話", html);
        Assert.Contains("キルミーベイベー", html);
        Assert.Contains("2/1 完走", html);
        var empty = await RenderPeriodAsync<AnnualPanel>("books/annual?year=2024",
            """{"year":2024,"month":0,"total_books":0,"books":[]}""", new() { ["Year"] = 2024, ["Category"] = "本" });
        Assert.Contains("この年の読了記録はありません", empty);
    }

    [Fact]
    public async Task TrophyCaseShowsGlobalCandidatesAndSelectedCategory()
    {
        var html = await RenderPeriodAsync<TrophyCase>("achievements/total", """
            {"anime":1,"books":0,"steam":null,"visits":5,"unlocked":1,"total":2,"rate":0.5,
             "next":[{"category":"運動","title":"月間ジム 8回","progress":5,"target":8,"unit":"回"}],
             "badges":[{"category":"アニメ","title":"完走作品","date":"2026-11-02","progress":1,"target":1,"unit":"話"}]}
            """, new() { ["Category"] = "アニメ" });
        foreach (var label in new[] { "1 / 2", "50%", "あと少し", "あと3回", "月間ジム 8回", "<progress", "2026/11/2 解除", "未取得" })
            Assert.Contains(label, html);
    }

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

    private static async Task<string> RenderAsync(string json, MonthlyPanel.Kind category = MonthlyPanel.Kind.Anime)
    {
        using var http = new HttpClient(new Handler("", json, category.ToString().ToLowerInvariant() + "/monthly")) { BaseAddress = new Uri("https://example.org") };
        using var services = new ServiceCollection().AddLogging().AddSingleton(new ScheduleViewerApiClient(http)).BuildServiceProvider();
        await using var renderer = new HtmlRenderer(services, services.GetRequiredService<ILoggerFactory>());
        return await renderer.Dispatcher.InvokeAsync(async () =>
        {
            var result = category != MonthlyPanel.Kind.Anime
                ? await renderer.RenderComponentAsync<MonthlyPanel>(Microsoft.AspNetCore.Components.ParameterView.FromDictionary(
                    new Dictionary<string, object?> { [nameof(MonthlyPanel.Category)] = category }))
                : await renderer.RenderComponentAsync<MonthlyAchievements>();
            return WebUtility.HtmlDecode(result.ToHtmlString());
        });
    }

    [Fact]
    public async Task LatestMonthRendersEpisodesAndCompletion()
    {
        var html = await RenderAsync(December);
        foreach (var label in new[] { "アニメ", "本", "Steam", "運動", "月間", "年間", "合計", "2026-12", "2話 · 1作品", "cover.jpg",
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

    [Fact]
    public async Task ExerciseContractAndBadgesUseSelectedMonth()
    {
        const string json = """
            {"year":2026,"month":11,"visits":1,"steps":1234,"km":1.2,"kcal":120,
             "days":[{"date":"2026-11-03","gym":true,"steps":1234,"km":1.2,"kcal":120,
               "sessions":[{"exercise_type":"STRENGTH_TRAINING","display_name":"","notes":"チェストプレス25kg×45回<br>レッグプレス30kg×45回"},
                           {"exercise_type":"TREADMILL","display_name":"","notes":""}]}],
             "badges":[{"title":"ジム累計","unit":"回","target":1,"progress":1,"unlocked_on":"2026-11-03"},
                       {"title":"月間ジム","unit":"回","target":4,"progress":1,"unlocked_on":null}]}
            """;
        using var http = new HttpClient(new Handler("?year=2026&month=11", json, "exercise/monthly"))
            { BaseAddress = new Uri("https://example.org") };
        var report = await new ScheduleViewerApiClient(http).GetMonthlyExerciseAsync(new DateOnly(2026, 11, 1));
        Assert.Equal(new DateOnly(2026, 11, 3), Assert.Single(report.Days).Date);
        var html = await RenderAsync(json, MonthlyPanel.Kind.Exercise);
        foreach (var text in new[] { "2026/11/3 解除", "あと3回", "<progress", "チェストプレス25kg×45回",
                                    "レッグプレス30kg×45回", "トレッドミル", "11/3", "120 kcal" })
            Assert.Contains(text, html);
    }

    private const string TrainingJson = """
        {"machines":[{"name":"プレス","sessions":2,"reps":40,"kg":1000}],"machine_kg":1000,
         "home_days":1,"home":[{"name":"ダンベル","sessions":1,"reps":45,"kg":135}],
         "home_badges":[{"title":"ダンベル","unit":"回","target":100,"progress":45}]}
        """;

    [Fact]
    public async Task TrainingBreakdownAppearsAcrossPeriods()
    {
        var json = $$"""
            {"year":2026,"month":11,"days":[{"date":"2026-11-03","sessions":[
             {"exercise_type":"STRENGTH_TRAINING","home":true,"notes":"ダンベル(3kg) 45回","display_name":""}]}],
             "badges":[],"training":{{TrainingJson}} }
            """;
        var monthly = await RenderAsync(json, MonthlyPanel.Kind.Exercise);
        Assert.Contains("宅トレバッジ", monthly);
        Assert.Contains("あと55回", monthly);
        Assert.Contains("ダンベル(3kg) 45回", monthly);
        var annual = await RenderPeriodAsync<AnnualPanel>("exercise/annual?year=2026",
            json.Replace("\"month\":11", "\"month\":0"), new() { ["Year"] = 2026, ["Category"] = "運動" });
        var total = await RenderPeriodAsync<TrophyCase>("achievements/total",
            $$"""{"visits":2,"next":[],"badges":[],"training":{{TrainingJson}} }""", new() { ["Category"] = "運動" });
        foreach (var html in new[] { monthly, annual, total })
        {
            Assert.Contains("使用 2回", html);
            Assert.Contains("1,000kg／1トン", html);
            Assert.Contains("実施 1日", html);
            Assert.Contains("135kg／0.135トン", html);
        }
    }

    [Fact]
    public async Task DecemberKeepsAllMonthlyGoalsVisibleAlongsideNewUnlocks()
    {
        var html = await RenderAsync("""
            {"year":2026,"month":12,"visits":4,"days":[],"badges":[
              {"title":"月間ジム","unit":"回","target":4,"progress":4,"unlocked_on":"2026-12-29"},
              {"title":"月間ジム","unit":"回","target":8,"progress":4},
              {"title":"月間ジム","unit":"回","target":12,"progress":4},
              {"title":"運動消費","unit":"kcal","target":1000,"progress":1000,"unlocked_on":"2026-12-30"},
              {"title":"ジム累計","unit":"回","target":10,"progress":10,"unlocked_on":"2026-12-28"}]}
            """, MonthlyPanel.Kind.Exercise);
        foreach (var label in new[] { "月間の運動バッジ", "2026/12/29 解除", "あと4回", "あと8回", "すべて見る", "ジム 4回" })
            Assert.Contains(label, html);
        Assert.DoesNotContain("その他は全期間", html);
    }

    [Fact]
    public async Task AnnualShowsYearlyProgressAndUnlocks()
    {
        var html = await RenderPeriodAsync<AnnualPanel>("exercise/annual?year=2026", """
            {"year":2026,"month":0,"visits":30,"days":[],"badges":[
              {"title":"年間ジム","unit":"回","target":25,"progress":25,"unlocked_on":"2026-11-30"},
              {"title":"年間ジム","unit":"回","target":50,"progress":30},
              {"title":"年間ジム","unit":"回","target":100,"progress":30},
              {"title":"2026年12月 月間ジム","unit":"回","target":4,"progress":4,"unlocked_on":"2026-12-29"}]}
            """, new() { ["Year"] = 2026, ["Category"] = "運動" });
        foreach (var label in new[] { "年間の運動バッジ", "年間ジム", "2026/11/30 解除", "あと20回", "あと70回", "2026年12月 月間ジム" })
            Assert.Contains(label, html);
        Assert.Equal(2, html.Split("<progress").Length - 1);
    }

    [Fact]
    public async Task EmptyExerciseMonth()
    {
        var html = await RenderAsync("""{"year":2026,"month":1,"days":[],"badges":[]}""", MonthlyPanel.Kind.Exercise);
        Assert.Contains("この月の運動記録はありません", html);
    }

    private const string Unlocks = """
        {"year":2026,"month":12,"total_achievements":2,"achievements":[
          {"title":"ゲームA","achievement_name":"冒険の始まり","icon_url":"win.png","unlocked_date":"2026-12-31"},
          {"title":"ゲームB","achievement_name":null,"icon_url":null,"unlocked_date":"2026-12-01"}]}
        """;

    [Fact]
    public async Task SteamContractUsesRequestedMonth()
    {
        using var http = new HttpClient(new Handler("?year=2026&month=12", Unlocks, "steam/monthly"))
            { BaseAddress = new Uri("https://example.org") };
        var report = await new ScheduleViewerApiClient(http).GetMonthlySteamAsync(new DateOnly(2026, 12, 1));
        Assert.Equal(2, report.TotalAchievements);
        Assert.Equal(new DateOnly(2026, 12, 31), report.Achievements[0].UnlockedDate);
        Assert.Equal("冒険の始まり", report.Achievements[0].AchievementName);
        Assert.Null(report.Achievements[1].IconUrl);
    }

    [Fact]
    public async Task SteamRendersIconsAndTitleOnlyRecords()
    {
        var html = await RenderAsync(Unlocks, MonthlyPanel.Kind.Steam);
        foreach (var label in new[] { "2026-12", "前月", "次月", "実績解除 2件", "ゲームA", "冒険の始まり",
            "win.png", "12/31", "ゲームB", "12/1" })
            Assert.Contains(label, html);
        Assert.Matches(@"<strong>冒険の始まり</strong>\s*<span>ゲームA</span>", html);
        Assert.Contains("<strong>ゲームB</strong>", html);
        Assert.Equal(1, html.Split("<img").Length - 1);
    }

    [Fact]
    public async Task EmptySteamMonthRendersWithoutError()
    {
        var html = await RenderAsync("""{"year":2026,"month":1,"total_achievements":0,"achievements":[]}""",
            MonthlyPanel.Kind.Steam);
        Assert.Contains("この月に解除したSteam実績はありません", html);
        Assert.Contains("実績解除 0件", html);
    }

    private const string Readings = """
        {"year":2026,"month":11,"total_books":2,"books":[
          {"title":"記録の本","thumbnail_url":"book.jpg","author":"作家","publisher":"出版社",
           "read_date":"2026-11-30","isbn10":"123456789X","isbn13":"9781234567897"},
          {"title":"表紙なし","thumbnail_url":"","author":null,"publisher":"","read_date":"2026-11-01"}]}
        """;

    [Fact]
    public async Task BookContractUsesRequestedMonth()
    {
        using var http = new HttpClient(new Handler("?year=2026&month=11", Readings, "books/monthly"))
            { BaseAddress = new Uri("https://example.org") };
        var report = await new ScheduleViewerApiClient(http).GetMonthlyBooksAsync(new DateOnly(2026, 11, 1));
        Assert.Equal(2, report.TotalBooks);
        Assert.Equal(new DateOnly(2026, 11, 30), report.Books[0].ReadDate);
        Assert.Equal("123456789X", report.Books[0].Isbn10);
        Assert.Equal("9781234567897", report.Books[0].Isbn13);
    }

    [Fact]
    public async Task BooksRenderRecordedMetadataAndFallback()
    {
        var html = await RenderAsync(Readings, MonthlyPanel.Kind.Books);
        foreach (var label in new[] { "2026-11", "前月", "次月", "2冊", "記録の本", "book.jpg", "作家",
            "出版社", "11/30", "表紙なし", "BOOK", "11/1" })
            Assert.Contains(label, html);
    }

    [Fact]
    public async Task EmptyBookMonthRendersWithoutError()
    {
        var html = await RenderAsync("""{"year":2026,"month":1,"total_books":0,"books":[]}""", MonthlyPanel.Kind.Books);
        Assert.Contains("この月の読了記録はありません", html);
        Assert.Contains("0冊", html);
    }

    [Fact]
    public async Task DailyRecordPreservesIsbnAndCoverForSelectedDate()
    {
        const string json = """
            [{"title":"記録の本","readDate":"2026-11-30","author":"作家","publisher":"出版社",
              "releasedDate":"","type":"文庫","isbn10":"123456789X","isbn13":"","caption":"紹介",
              "thumbnail":"book.jpg","rating":"4"}]
            """;
        using var http = new HttpClient(new Handler("?date=2026-11-30", json, "books/records"))
            { BaseAddress = new Uri("https://example.org") };
        var day = new DateOnly(2026, 11, 30);
        var book = Assert.Single(await new ScheduleViewerApiClient(http).GetBooksAsync(day));
        Assert.Equal(day, book.ReadDate);
        Assert.Equal("book.jpg", book.Thumbnail);
        Assert.Equal("123456789X", book.Isbn10);
    }
}
