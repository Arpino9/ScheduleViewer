using ScheduleViewer.Web.Models;

namespace ScheduleViewer.Web.Tests;

public sealed class PixivDictionaryTests
{
    [Theory]
    [InlineData("お兄ちゃんはおしまい！", "お兄ちゃんはおしまい!")]
    [InlineData("アニマエール！", "アニマエール!")]
    [InlineData("アニマエール!", "アニマエール!")]
    [InlineData("作品！！ 第2期？", "作品!! 第2期？")]
    public void ReplacesOnlyFullWidthExclamationMarks(string title, string expected)
    {
        Assert.Equal("https://dic.pixiv.net/a/" + Uri.EscapeDataString(expected),
            PixivDictionary.GetArticleUrl(title));
    }
}
