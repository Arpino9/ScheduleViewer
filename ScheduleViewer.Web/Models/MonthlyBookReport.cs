namespace ScheduleViewer.Web.Models;

public sealed record MonthlyBookReport(int Year, int Month, int TotalBooks, MonthlyBook[] Books);
public sealed record MonthlyBook(string Title, string? ThumbnailUrl, string? Author, string? Publisher,
    DateOnly ReadDate, string? Isbn10, string? Isbn13);
