using ScheduleViewer.Web.Models;

namespace ScheduleViewer.Web.Tests;

public sealed class AttachmentLinkRecordTests
{
    [Theory]
    [InlineData(null, "📎")]
    [InlineData("", "📎")]
    [InlineData("  ", "📎")]
    [InlineData("application/octet-stream", "📎")]
    [InlineData("application/PDF", "📕")]
    [InlineData("image/png", "🖼️")]
    public void IconMatchesMimeTypeOrFallsBackToPaperclip(string? mimeType, string expected)
    {
        var attachment = new AttachmentLinkRecord("資料", "https://example.com/file", mimeType);

        Assert.Equal(expected, attachment.Icon);
    }
}
