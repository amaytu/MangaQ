namespace MangaQ.Core;

/// <summary>
/// Escolhe o título ORIGINAL romanizado de uma obra — nunca a tradução.
/// 1) Obra asiática: "ja-ro" / "ko-ro" / "zh-ro" no título principal ou alternativos.
/// 2) Obra ocidental: título no próprio idioma original (ex.: "en" para HQ americana).
/// 3) Fallback: título principal (na MangaDex normalmente já é o romanizado).
/// </summary>
public static class TitleResolver
{
    private static readonly Dictionary<string, string> RomanizedKey = new()
    {
        ["ja"] = "ja-ro",
        ["ko"] = "ko-ro",
        ["zh"] = "zh-ro",
        ["zh-hk"] = "zh-ro",
    };

    public static string Resolve(
        IReadOnlyDictionary<string, string> title,
        IEnumerable<IReadOnlyDictionary<string, string>> altTitles,
        string? originalLanguage)
    {
        var all = new List<IReadOnlyDictionary<string, string>> { title };
        all.AddRange(altTitles);
        var lang = originalLanguage ?? "ja";

        if (RomanizedKey.TryGetValue(lang, out var roKey))
        {
            var ro = FirstValue(all, roKey);
            if (ro is not null) return ro;
        }
        else
        {
            var native = FirstValue(all, lang);
            if (native is not null) return native;
        }

        return title.TryGetValue("en", out var en) && !string.IsNullOrWhiteSpace(en)
            ? en
            : title.Values.FirstOrDefault(v => !string.IsNullOrWhiteSpace(v)) ?? "Sem título";
    }

    /// <summary>Outros títulos úteis para busca (sem traduções duplicadas do principal).</summary>
    public static IReadOnlyList<string> Alternatives(
        string resolved,
        IEnumerable<IReadOnlyDictionary<string, string>> altTitles,
        string? originalLanguage)
    {
        var keep = new HashSet<string> { originalLanguage ?? "ja", Lang.PtBr, "en" };
        if (originalLanguage is not null && RomanizedKey.TryGetValue(originalLanguage, out var ro)) keep.Add(ro);
        return altTitles
            .SelectMany(d => d.Where(kv => keep.Contains(kv.Key)).Select(kv => kv.Value))
            .Where(v => !string.IsNullOrWhiteSpace(v) && !v.Equals(resolved, StringComparison.OrdinalIgnoreCase))
            .Distinct(StringComparer.OrdinalIgnoreCase)
            .Take(8)
            .ToList();
    }

    private static string? FirstValue(IEnumerable<IReadOnlyDictionary<string, string>> maps, string key) =>
        maps.Select(m => m.TryGetValue(key, out var v) ? v : null)
            .FirstOrDefault(v => !string.IsNullOrWhiteSpace(v));
}
