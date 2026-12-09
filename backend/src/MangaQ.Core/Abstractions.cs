namespace MangaQ.Core;

/// <summary>
/// Fonte de conteúdo (obras, capítulos e páginas). Toda implementação DEVE
/// devolver apenas capítulos em <see cref="Lang.PtBr"/>.
/// </summary>
public interface IContentProvider
{
    string Name { get; }

    Task<PagedResult<MangaSummary>> SearchAsync(MangaQuery query, CancellationToken ct);
    Task<MangaDetails> GetMangaAsync(string mangaId, CancellationToken ct);
    Task<IReadOnlyList<ChapterSummary>> GetChaptersAsync(string mangaId, CancellationToken ct);
    Task<ChapterSummary> GetChapterAsync(string chapterId, CancellationToken ct);
    Task<PageList> GetPagesAsync(string chapterId, bool dataSaver, CancellationToken ct);
    Task<IReadOnlyList<RecentChapter>> GetRecentAsync(ContentType type, int limit, CancellationToken ct);
    Task<IReadOnlyList<Genre>> GetGenresAsync(CancellationToken ct);
}

/// <summary>
/// Complementa os detalhes de uma obra com dados de outra fonte (nota, banner...).
/// Falhas de enriquecimento nunca devem derrubar a requisição principal.
/// </summary>
public interface IMetadataEnricher
{
    string Name { get; }
    bool CanEnrich(MangaDetails manga);
    Task<Enrichment?> EnrichAsync(MangaDetails manga, CancellationToken ct);
}
