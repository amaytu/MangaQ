namespace MangaQ.Core;

/// <summary>
/// Escolhe o nome MAIS CONHECIDO da obra: o título principal da MangaDex
/// (ex.: "Tokyo Ghoul", "Solo Leveling"). Só sem título principal usa o romanizado
/// ("ja-ro"/"ko-ro"/"zh-ro") ou o título no idioma original.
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
        if (title.TryGetValue("en", out var main) && !string.IsNullOrWhiteSpace(main)) return main;
        var first = title.Values.FirstOrDefault(v => !string.IsNullOrWhiteSpace(v));
        if (first is not null) return first;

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

        return FirstValue(altTitles, "en") ?? "Sem título";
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
