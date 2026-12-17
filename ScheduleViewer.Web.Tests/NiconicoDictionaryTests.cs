using ScheduleViewer.Web.Models;

namespace ScheduleViewer.Web.Tests;

public sealed class NiconicoDictionaryTests
{
    [Theory]
    [InlineData("アニマエール！", "%E3%82%A2%E3%83%8B%E3%83%9E%E3%82%A8%E3%83%BC%E3%83%AB%EF%BC%81")]
    [InlineData("A/B #1?", "A%2FB%20%231%3F")]
    public void EncodesOriginalTitleAsOnePathSegment(string title, string encodedTitle)
    {
        Assert.Equal("https://dic.nicovideo.jp/a/" + encodedTitle, NiconicoDictionary.GetArticleUrl(title));
    }
}
