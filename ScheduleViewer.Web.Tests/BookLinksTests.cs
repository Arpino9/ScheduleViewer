using ScheduleViewer.Web.Models;

namespace ScheduleViewer.Web.Tests;

public sealed class BookLinksTests
{
    [Theory]
    [InlineData("", "978-4815637521", "4815637520")]
    [InlineData("", "9784088807232", "4088807235")]
    [InlineData("", "9784088807553", "4088807553")]
    [InlineData("4-0888-0755-3", "9784088807550", "4088807553")]
    [InlineData("0-8044-2957-x", "", "080442957X")]
    public void LinksToTheRecordedEditionEvenWithTheSameTitle(string isbn10, string isbn13, string expected)
    {
        var links = BookLinks.Create("同じシリーズ", isbn10, isbn13);
        Assert.NotNull(links);
        Assert.Equal($"https://booklog.jp/item/1/{expected}", links.Booklog);
        Assert.Equal($"https://bookmeter.com/b/{expected}", links.Bookmeter);
    }

    [Theory]
    [InlineData("", "")]
    [InlineData("4088807230", "9784088807230")]
    [InlineData("", "9791234567896")]
    public void SearchRetainsVolumeAndEscapesSpecialCharacters(string isbn10, string isbn13)
    {
        const string title = "本 & 本 第2巻";
        var links = BookLinks.Create(title, isbn10, isbn13);
        Assert.NotNull(links);
        Assert.Equal("https://booklog.jp/search?keyword=" + Uri.EscapeDataString(title), links.Booklog);
        Assert.Equal("https://bookmeter.com/search?keyword=" + Uri.EscapeDataString(title), links.Bookmeter);
    }

    [Fact]
    public void OmitsEmptySearch() => Assert.Null(BookLinks.Create(" ", "", ""));
}
