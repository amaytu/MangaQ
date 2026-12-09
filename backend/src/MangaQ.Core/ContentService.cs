using Microsoft.Extensions.Caching.Memory;
using Microsoft.Extensions.Logging;

namespace MangaQ.Core;

/// <summary>Tempo de cache de cada tipo de dado.</summary>
public sealed class CacheOptions
{
    public TimeSpan Search { get; set; } = TimeSpan.FromMinutes(10);
    public TimeSpan Manga { get; set; } = TimeSpan.FromHours(1);
    public TimeSpan Chapters { get; set; } = TimeSpan.FromMinutes(10);
    public TimeSpan Recent { get; set; } = TimeSpan.FromMinutes(3);
    public TimeSpan Pages { get; set; } = TimeSpan.FromMinutes(10); // URLs do MD@Home expiram
    public TimeSpan Genres { get; set; } = TimeSpan.FromHours(24);
    public TimeSpan Enrichment { get; set; } = TimeSpan.FromHours(12);
}

/// <summary>
/// Fachada usada pelos endpoints: junta provedor de conteúdo, enriquecedores e cache.
/// </summary>
public sealed class ContentService(
    IContentProvider provider,
    IEnumerable<IMetadataEnricher> enrichers,
    IMemoryCache cache,
    CacheOptions ttl,
    ILogger<ContentService> logger)
{
    public Task<PagedResult<MangaSummary>> SearchAsync(MangaQuery q, CancellationToken ct) =>
        Cached($"search:{q.CacheKey}", ttl.Search, () => provider.SearchAsync(q, ct));

    public Task<IReadOnlyList<Genre>> GenresAsync(CancellationToken ct) =>
        Cached("genres", ttl.Genres, () => provider.GetGenresAsync(ct));

    public async Task<HomeFeed> HomeAsync(ContentType type, CancellationToken ct)
    {
        var recent = Cached($"recent:{type}", ttl.Recent, () => provider.GetRecentAsync(type, 15, ct));
        var popular = SearchAsync(new MangaQuery(Type: type, Sort: SortOrder.Popular), ct);
        await Task.WhenAll(recent, popular);
        return new HomeFeed(type, recent.Result, popular.Result);
    }

    public async Task<MangaDetails> MangaAsync(string id, bool enrich, CancellationToken ct)
    {
        var manga = await Cached($"manga:{id}", ttl.Manga, () => provider.GetMangaAsync(id, ct));
        if (!enrich) return manga;

        // GetOrCreateAsync também guarda "sem resultado" (null), evitando consultar de novo.
        var enrichment = await cache.GetOrCreateAsync($"enrich:{id}", entry =>
        {
            entry.AbsoluteExpirationRelativeToNow = ttl.Enrichment;
            return EnrichAsync(manga, ct);
        });
        return manga with { Enrichment = enrichment };
    }

    public async Task<IReadOnlyList<ChapterSummary>> ChaptersAsync(string mangaId, bool newestFirst, string? scanGroup, CancellationToken ct)
    {
        var all = await Cached($"chapters:{mangaId}", ttl.Chapters, () => provider.GetChaptersAsync(mangaId, ct));
        var filtered = scanGroup is null ? all : all.Where(c => c.ScanGroup.Equals(scanGroup, StringComparison.OrdinalIgnoreCase));
        return ChapterNavigator.Sort(filtered, newestFirst);
    }

    /// <summary>Capítulo + obra + anterior/próximo (preferindo a mesma scan).</summary>
    public async Task<ChapterDetails> ChapterAsync(string chapterId, CancellationToken ct)
    {
        var chapter = await Cached($"chapter:{chapterId}", ttl.Chapters, () => provider.GetChapterAsync(chapterId, ct));
        var mangaTask = MangaAsync(chapter.MangaId, enrich: false, ct);
        var allTask = ChaptersAsync(chapter.MangaId, newestFirst: true, scanGroup: null, ct);
        await Task.WhenAll(mangaTask, allTask);

        var m = mangaTask.Result;
        var (prev, next) = ChapterNavigator.Neighbours(chapter, allTask.Result);
        return new ChapterDetails(chapter, new MangaSummary(m.Id, m.Title, m.CoverUrl, m.Type, m.Status, m.Year), prev, next);
    }

    public Task<PageList> PagesAsync(string chapterId, bool dataSaver, CancellationToken ct) =>
        Cached($"pages:{chapterId}:{dataSaver}", ttl.Pages, () => provider.GetPagesAsync(chapterId, dataSaver, ct));

    private async Task<Enrichment?> EnrichAsync(MangaDetails manga, CancellationToken ct)
    {
        foreach (var e in enrichers.Where(e => e.CanEnrich(manga)))
        {
            try
            {
                var result = await e.EnrichAsync(manga, ct);
                if (result is not null) return result;
            }
            catch (Exception ex) when (ex is not OperationCanceledException)
            {
                // Enriquecimento é opcional: registra e segue.
                logger.LogWarning(ex, "Falha ao enriquecer {MangaId} com {Enricher}", manga.Id, e.Name);
            }
        }
        return null;
    }

    private async Task<T> Cached<T>(string key, TimeSpan duration, Func<Task<T>> factory)
    {
        if (cache.TryGetValue(key, out T? hit) && hit is not null) return hit;
        var value = await factory();
        if (value is not null) cache.Set(key, value, duration);
        return value;
    }
}
