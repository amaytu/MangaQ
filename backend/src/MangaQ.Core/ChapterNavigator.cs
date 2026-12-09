using System.Globalization;

namespace MangaQ.Core;

/// <summary>
/// Encontra o capítulo anterior/próximo pelo número. Quando o mesmo número
/// existe em mais de uma scan, prefere a scan do capítulo atual.
/// </summary>
public static class ChapterNavigator
{
    public static (ChapterSummary? Previous, ChapterSummary? Next) Neighbours(
        ChapterSummary current, IReadOnlyList<ChapterSummary> all)
    {
        if (!TryNumber(current.Number, out var n)) return (null, null);

        var byNumber = all
            .Where(c => TryNumber(c.Number, out _))
            .GroupBy(c => Number(c.Number))
            .ToDictionary(g => g.Key, g => g.ToList());

        var prevKey = byNumber.Keys.Where(k => k < n).DefaultIfEmpty(decimal.MinValue).Max();
        var nextKey = byNumber.Keys.Where(k => k > n).DefaultIfEmpty(decimal.MaxValue).Min();

        return (
            prevKey == decimal.MinValue ? null : Pick(byNumber[prevKey], current.ScanGroup),
            nextKey == decimal.MaxValue ? null : Pick(byNumber[nextKey], current.ScanGroup));
    }

    /// <summary>Ordena por número (decrescente = mais novos primeiro); sem número vai para o fim.</summary>
    public static IReadOnlyList<ChapterSummary> Sort(IEnumerable<ChapterSummary> chapters, bool newestFirst = true)
    {
        var withNumber = chapters.Select(c => (c, ok: TryNumber(c.Number, out var v), v));
        var ordered = newestFirst
            ? withNumber.OrderByDescending(x => x.ok).ThenByDescending(x => x.v).ThenByDescending(x => x.c.PublishedAt)
            : withNumber.OrderByDescending(x => x.ok).ThenBy(x => x.v).ThenBy(x => x.c.PublishedAt);
        return ordered.Select(x => x.c).ToList();
    }

    private static ChapterSummary Pick(List<ChapterSummary> list, string scan) =>
        list.FirstOrDefault(c => c.ScanGroup == scan) ?? list[0];

    private static bool TryNumber(string? s, out decimal value) =>
        decimal.TryParse(s, NumberStyles.Number, CultureInfo.InvariantCulture, out value);

    private static decimal Number(string? s) => TryNumber(s, out var v) ? v : 0;
}
