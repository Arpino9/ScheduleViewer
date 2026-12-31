namespace ScheduleViewer.Web.Models;

public sealed record AttachmentLinkRecord(
    string Title,
    string Url,
    string? MimeType)
{
    public string Icon => GetAttachmentIcon(MimeType);

    private static string GetAttachmentIcon(string? mimeType)
    {
        if (string.IsNullOrWhiteSpace(mimeType)) return "📎";
        if (mimeType.Contains("pdf", StringComparison.OrdinalIgnoreCase)) return "📕";
        if (mimeType.Contains("image", StringComparison.OrdinalIgnoreCase)) return "🖼️";
        if (mimeType.Contains("video", StringComparison.OrdinalIgnoreCase)) return "🎬";
        if (mimeType.Contains("audio", StringComparison.OrdinalIgnoreCase)) return "🎵";
        if (mimeType.Contains("spreadsheet", StringComparison.OrdinalIgnoreCase) || mimeType.Contains("excel", StringComparison.OrdinalIgnoreCase)) return "📊";
        if (mimeType.Contains("presentation", StringComparison.OrdinalIgnoreCase) || mimeType.Contains("powerpoint", StringComparison.OrdinalIgnoreCase)) return "📽️";
        if (mimeType.Contains("document", StringComparison.OrdinalIgnoreCase) || mimeType.Contains("word", StringComparison.OrdinalIgnoreCase)) return "📘";
        return "📎";
    }
}
