using System.Text.Json;
using MangaQ.Core;

namespace MangaQ.Infrastructure.MangaDex;

/// <summary>Converte DTOs da MangaDex no domínio do MangaQ (título original, PT-BR).</summary>
internal static class MangaDexMapper
{
    public const string CoverBase = "https://uploads.mangadex.org/covers";

    public static MangaSummary ToSummary(MdManga m)
    {
        var a = m.Attributes;
        var lang = a.OriginalLanguage;
        return new MangaSummary(
            Id: m.Id,
            Title: ResolveTitle(a),
            CoverUrl: CoverUrl(m.Id, m.Relationships, 256),
            Type: ContentTypes.FromLanguage(lang),
            Status: ParseStatus(a.Status),
            Year: a.Year);
    }

    public static MangaDetails ToDetails(MdManga m)
    {
        var a = m.Attributes;
        var type = ContentTypes.FromLanguage(a.OriginalLanguage);
        var title = ResolveTitle(a);
        var description = MdJson.Map(a.Description);
        description.TryGetValue(Lang.PtBr, out var pt);
        description.TryGetValue("en", out var en);
        pt = string.IsNullOrWhiteSpace(pt) ? null : pt.Trim();
        en = string.IsNullOrWhiteSpace(en) ? null : en.Trim();
        var links = MdJson.Map(a.Links);
        var status = ParseStatus(a.Status);

        return new MangaDetails(
            Id: m.Id,
            Title: title,
            AltTitles: TitleResolver.Alternatives(title, AltTitles(a), a.OriginalLanguage),
            Synopsis: pt ?? en,
            SynopsisIsFallback: pt is null && en is not null,
            CoverUrl: CoverUrl(m.Id, m.Relationships, 512),
            Type: type,
            DefaultDirection: type.DefaultDirection(),
            Status: status,
            StatusLabel: status is { } s ? PtBr.StatusLabel(s) : null,
            Year: a.Year,
            Authors: (m.Relationships ?? [])
                .Where(r => r.Type is "author" or "artist")
                .Select(r => MdJson.String(r.Attributes, "name"))
                .OfType<string>()
                .Distinct()
                .ToList(),
            Genres: (a.Tags ?? [])
                .Where(t => t.Attributes.Group is "genre" or "theme")
                .Select(t => MdJson.Map(t.Attributes.Name).GetValueOrDefault("en"))
                .OfType<string>()
                .Select(PtBr.Tag)
                .ToList(),
            Links: new ExternalLinks(
                AniListId: links.GetValueOrDefault("al"),
                MyAnimeListId: links.GetValueOrDefault("mal"),
                MangaUpdatesId: links.GetValueOrDefault("mu")));
    }

    public static ChapterSummary ToChapter(MdChapter c, string? mangaIdFallback = null)
    {
        var a = c.Attributes;
        var rels = c.Relationships ?? [];
        return new ChapterSummary(
            Id: c.Id,
            MangaId: rels.FirstOrDefault(r => r.Type == "manga")?.Id ?? mangaIdFallback ?? "",
            Number: a.Chapter,
            Volume: a.Volume,
            Title: string.IsNullOrWhiteSpace(a.Title) ? null : a.Title,
            Label: PtBr.ChapterLabel(a.Chapter, a.Title),
            ScanGroup: GroupNames(rels),
            Pages: a.Pages,
            PublishedAt: a.ReadableAt ?? a.PublishAt,
            Language: string.IsNullOrWhiteSpace(a.TranslatedLanguage) ? Lang.PtBr : a.TranslatedLanguage);
    }

    /// <summary>Capítulos em parceria têm vários grupos ("A &amp; B"); sem grupo = enviado por usuário.</summary>
    private static string GroupNames(IEnumerable<MdRelationship> rels)
    {
        var names = rels.Where(r => r.Type == "scanlation_group")
            .Select(r => MdJson.String(r.Attributes, "name"))
            .Where(n => !string.IsNullOrWhiteSpace(n))
            .Distinct()
            .ToList();
        return names.Count == 0 ? "Sem grupo" : string.Join(" & ", names);
    }

    /// <summary>
    /// Junta pt-br e pt: um capítulo "pt" só entra quando aquele número não tem versão pt-br.
    /// Ordena por número (numérico) decrescente e, no empate, pelo mais recente.
    /// </summary>
    public static IReadOnlyList<ChapterSummary> MergeLanguages(IEnumerable<ChapterSummary> all)
    {
        var list = all.DistinctBy(c => c.Id).ToList();
        var br = list.Where(c => c.Language == Lang.PtBr).ToList();
        var brNumbers = br.Select(c => Num(c.Number)).OfType<decimal>().ToHashSet();
        var brHasOneshot = br.Any(c => Num(c.Number) is null);
        var pt = list.Where(c => c.Language != Lang.PtBr)
            .Where(c => Num(c.Number) is { } n ? !brNumbers.Contains(n) : !brHasOneshot);
        return br.Concat(pt)
            .OrderByDescending(c => Num(c.Number) ?? -1m)
            .ThenByDescending(c => c.PublishedAt ?? DateTimeOffset.MinValue)
            .ToList();
    }

    private static decimal? Num(string? n) =>
        decimal.TryParse(n?.Replace(',', '.'), System.Globalization.NumberStyles.Number,
            System.Globalization.CultureInfo.InvariantCulture, out var v) ? v : null;

    /// <summary>Capítulo recente com a obra embutida (precisa de includes[]=manga).</summary>
    public static RecentChapter? ToRecent(MdChapter c)
    {
        var mangaRel = c.Relationships?.FirstOrDefault(r => r.Type == "manga");
        if (mangaRel?.Attributes is not { ValueKind: JsonValueKind.Object } attrs) return null;
        var mangaAttrs = attrs.Deserialize<MdMangaAttributes>(MdJson.Options);
        if (mangaAttrs is null || IsAdult(mangaAttrs.ContentRating)) return null;
        var summary = new MangaSummary(
            mangaRel.Id, ResolveTitle(mangaAttrs), CoverUrl: null,
            ContentTypes.FromLanguage(mangaAttrs.OriginalLanguage), ParseStatus(mangaAttrs.Status), mangaAttrs.Year);
        return new RecentChapter(ToChapter(c), summary);
    }

    public static Genre ToGenre(MdTag t) =>
        new(t.Id, PtBr.Tag(MdJson.Map(t.Attributes.Name).GetValueOrDefault("en") ?? "?"), t.Attributes.Group);

    /// <summary>Capítulos hospedados fora da MangaDex (externalUrl) não têm páginas.</summary>
    public static bool IsReadable(MdChapter c) =>
        c.Attributes.ExternalUrl is null && c.Attributes.Pages > 0
        && string.Equals(c.Attributes.TranslatedLanguage, Lang.PtBr, StringComparison.OrdinalIgnoreCase);

    /// <summary>Bloqueio fixo: erotica e pornographic nunca são exibidos.</summary>
    public static bool IsAdult(string? contentRating) => contentRating is "erotica" or "pornographic";

    public static PubStatus? ParseStatus(string? s) => s switch
    {
        "ongoing" => PubStatus.Ongoing,
        "completed" => PubStatus.Completed,
        "hiatus" => PubStatus.Hiatus,
        "cancelled" => PubStatus.Cancelled,
        _ => null,
    };

    public static string StatusParam(PubStatus s) => s switch
    {
        PubStatus.Ongoing => "ongoing",
        PubStatus.Completed => "completed",
        PubStatus.Hiatus => "hiatus",
        _ => "cancelled",
    };

    public static (string Field, string Direction) SortParam(SortOrder sort, bool hasText) => sort switch
    {
        SortOrder.Popular when hasText => ("relevance", "desc"),
        SortOrder.Relevance => hasText ? ("relevance", "desc") : ("followedCount", "desc"),
        SortOrder.Updated => ("latestUploadedChapter", "desc"),
        SortOrder.New => ("createdAt", "desc"),
        SortOrder.Rating => ("rating", "desc"),
        SortOrder.Title => ("title", "asc"),
        _ => ("followedCount", "desc"),
    };

    private static string ResolveTitle(MdMangaAttributes a) =>
        TitleResolver.Resolve(MdJson.Map(a.Title), AltTitles(a), a.OriginalLanguage);

    private static IEnumerable<IReadOnlyDictionary<string, string>> AltTitles(MdMangaAttributes a) =>
        (a.AltTitles ?? []).Select(e => MdJson.Map(e));

    private static string? CoverUrl(string mangaId, List<MdRelationship>? rels, int size)
    {
        var file = rels?.Where(r => r.Type == "cover_art").Select(r => MdJson.String(r.Attributes, "fileName")).FirstOrDefault();
        return file is null ? null : $"{CoverBase}/{mangaId}/{file}.{size}.jpg";
    }
}
