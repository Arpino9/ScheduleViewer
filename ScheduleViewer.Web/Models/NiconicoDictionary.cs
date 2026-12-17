namespace ScheduleViewer.Web.Models;

public static class NiconicoDictionary
{
    public static string GetArticleUrl(string title) =>
        $"https://dic.nicovideo.jp/a/{Uri.EscapeDataString(title.Replace('！', '!'))}";
}
