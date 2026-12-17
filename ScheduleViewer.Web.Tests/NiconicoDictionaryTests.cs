using ScheduleViewer.Web.Models;

namespace ScheduleViewer.Web.Tests;

public sealed class NiconicoDictionaryTests
{
    [Theory]
    [InlineData("アニマエール！", "%E3%82%A2%E3%83%8B%E3%83%9E%E3%82%A8%E3%83%BC%E3%83%AB%21")]
    [InlineData("干物妹！うまるちゃん", "%E5%B9%B2%E7%89%A9%E5%A6%B9%21%E3%81%86%E3%81%BE%E3%82%8B%E3%81%A1%E3%82%83%E3%82%93")]
    [InlineData("A！！B!", "A%21%21B%21")]
    [InlineData("A/B #1?", "A%2FB%20%231%3F")]
    public void NormalizesExclamationMarksBeforeEncodingTitle(string title, string encodedTitle)
    {
        Assert.Equal("https://dic.nicovideo.jp/a/" + encodedTitle, NiconicoDictionary.GetArticleUrl(title));
    }
}
