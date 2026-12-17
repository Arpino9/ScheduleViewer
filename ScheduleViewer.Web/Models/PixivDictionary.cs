namespace ScheduleViewer.Web.Models;

public static class PixivDictionary
{
    public static string GetArticleUrl(string title)
    {
        var articleTitle = title.Replace('！', '!');

        return $"https://dic.pixiv.net/a/{Uri.EscapeDataString(articleTitle)}";
    }
}
