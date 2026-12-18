namespace ScheduleViewer.Web.Models;

public sealed record BookLinks(string Booklog, string Bookmeter)
{
    public static BookLinks? Create(string title, string isbn10, string isbn13)
    {
        // Both sites accept the volume-specific ISBN-10, including a final X.
        var code = ToIsbn10(isbn13) ?? ToIsbn10(isbn10);
        if (code is not null)
        {
            return new($"https://booklog.jp/item/1/{code}", $"https://bookmeter.com/b/{code}");
        }

        if (string.IsNullOrWhiteSpace(title)) return null;
        var keyword = Uri.EscapeDataString(title.Trim());
        return new($"https://booklog.jp/search?keyword={keyword}", $"https://bookmeter.com/search?keyword={keyword}");
    }

    private static string? ToIsbn10(string value)
    {
        var code = value.Replace("-", "").Replace(" ", "").Trim().ToUpperInvariant();
        if (code.Length == 13)
        {
            if (!code.StartsWith("978", StringComparison.Ordinal) || !code.All(char.IsAsciiDigit)) return null;
            var sum = 0;
            for (var i = 0; i < 13; i++)
                sum += (code[i] - '0') * (i % 2 == 0 ? 1 : 3);
            if (sum % 10 != 0) return null;
            code = code[3..12];
        }
        else if (code.Length != 10) return null;

        var body = code[..9];
        if (!body.All(char.IsAsciiDigit)) return null;
        var weightedSum = 0;
        for (var i = 0; i < 9; i++)
            weightedSum += (body[i] - '0') * (10 - i);
        var checkDigit = "0123456789X"[(11 - weightedSum % 11) % 11];
        if (code.Length == 10 && code[9] != checkDigit) return null;
        return body + checkDigit;
    }
}
