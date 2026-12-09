namespace MangaQ.Core;

// Enums são serializados como string camelCase (configurado na API).

/// <summary>Idioma fixo de todo o conteúdo servido pela API.</summary>
public static class Lang
{
    public const string PtBr = "pt-br";

    /// <summary>Português sem região: scans brasileiras que não marcaram "pt-br". Só entra como reserva.</summary>
    public const string Pt = "pt";
}

public enum ContentType { Manga, Manhwa, Manhua, Hq }

public enum ReadingDirection { LeftToRight, RightToLeft, Vertical }

public enum PubStatus { Ongoing, Completed, Hiatus, Cancelled }

public enum SortOrder { Popular, Updated, New, Rating, Title, Relevance }

public static class ContentTypes
{
    private static readonly Dictionary<ContentType, string[]> Languages = new()
    {
        [ContentType.Manga] = ["ja"],
        [ContentType.Manhwa] = ["ko"],
        [ContentType.Manhua] = ["zh", "zh-hk"],
        [ContentType.Hq] = ["en", "fr", "es", "it", "pt-br", "pt", "de"],
    };

    public static IReadOnlyList<string> OriginalLanguages(this ContentType type) => Languages[type];

    public static ContentType FromLanguage(string? lang)
    {
        foreach (var (type, langs) in Languages)
            if (langs.Contains(lang ?? "")) return type;
        return ContentType.Hq;
    }

    public static ReadingDirection DefaultDirection(this ContentType type) => type switch
    {
        ContentType.Manga => ReadingDirection.RightToLeft,
        ContentType.Manhwa or ContentType.Manhua => ReadingDirection.Vertical,
        _ => ReadingDirection.LeftToRight,
    };
}

/// <summary>Item de listagem (grades, busca, populares).</summary>
public sealed record MangaSummary(
    string Id,
    string Title,
    string? CoverUrl,
    ContentType Type,
    PubStatus? Status,
    int? Year);

/// <summary>Página de detalhes da obra.</summary>
public sealed record MangaDetails(
    string Id,
    string Title,
    IReadOnlyList<string> AltTitles,
    string? Synopsis,
    bool SynopsisIsFallback,
    string? CoverUrl,
    ContentType Type,
    ReadingDirection DefaultDirection,
    PubStatus? Status,
    string? StatusLabel,
    int? Year,
    IReadOnlyList<string> Authors,
    IReadOnlyList<string> Genres,
    ExternalLinks Links,
    Enrichment? Enrichment = null);

/// <summary>IDs da obra em outros serviços (vêm da MangaDex).</summary>
public sealed record ExternalLinks(string? AniListId, string? MyAnimeListId, string? MangaUpdatesId);

/// <summary>Dados extras de outras fontes (AniList, Comic Vine).</summary>
public sealed record Enrichment(
    string Source,
    int? Score,
    string? BannerUrl,
    string? CoverUrlHd,
    string? SiteUrl,
    string? Publisher = null);

public sealed record ChapterSummary(
    string Id,
    string MangaId,
    string? Number,
    string? Volume,
    string? Title,
    string Label,
    string ScanGroup,
    int Pages,
    DateTimeOffset? PublishedAt,
    string Language = Lang.PtBr);

public sealed record ChapterDetails(
    ChapterSummary Chapter,
    MangaSummary Manga,
    ChapterSummary? Previous,
    ChapterSummary? Next);

public sealed record PageList(string ChapterId, bool DataSaver, IReadOnlyList<string> Pages);

public sealed record RecentChapter(ChapterSummary Chapter, MangaSummary Manga);

public sealed record Genre(string Id, string Name, string Group);

public sealed record HomeFeed(ContentType Type, IReadOnlyList<RecentChapter> Recent, PagedResult<MangaSummary> Popular);

public sealed record PagedResult<T>(IReadOnlyList<T> Items, int Offset, int Limit, int Total)
{
    public bool HasMore => Offset + Items.Count < Total;
}

/// <summary>Parâmetros de busca/listagem.</summary>
public sealed record MangaQuery(
    string? Text = null,
    ContentType? Type = null,
    IReadOnlyList<string>? GenreIds = null,
    IReadOnlyList<PubStatus>? Status = null,
    SortOrder Sort = SortOrder.Popular,
    IReadOnlyList<string>? Ids = null,
    int Offset = 0,
    int Limit = 30)
{
    /// <summary>Chave estável para cache.</summary>
    public string CacheKey =>
        $"q={Text}|t={Type}|g={string.Join(',', GenreIds ?? [])}|s={string.Join(',', Status ?? [])}|o={Sort}|ids={string.Join(',', Ids ?? [])}|{Offset}|{Limit}";
}
