using System.Net;
using System.Net.Http.Json;
using System.Text;
using MangaQ.Core;

namespace MangaQ.Infrastructure.MangaDex;

public sealed class MangaDexOptions
{
    public const string Section = "MangaDex";
    public string BaseUrl { get; set; } = "https://api.mangadex.org/";
    public string UserAgent { get; set; } = "MangaQ/0.1 (+https://github.com/amaytu/MangaQ)";
    /// <summary>Limite oficial: ~5 requisições/s por IP.</summary>
    public int RequestsPerSecond { get; set; } = 5;
    public string[] ContentRatings { get; set; } = ["safe", "suggestive"];
}

/// <summary>
/// Provedor de conteúdo da MangaDex. Todo capítulo é filtrado para PT-BR
/// (translatedLanguage[]=pt-br) e toda obra listada tem tradução PT-BR
/// (availableTranslatedLanguage[]=pt-br).
/// </summary>
public sealed class MangaDexProvider(HttpClient http, MangaDexOptions options) : IContentProvider
{
    public string Name => "MangaDex";

    private const int FeedPageSize = 500;   // máximo aceito por /manga/{id}/feed
    private const int MaxChapters = 10_000; // limite offset+limit da MangaDex

    public async Task<PagedResult<MangaSummary>> SearchAsync(MangaQuery q, CancellationToken ct)
    {
        var url = new UrlBuilder("manga")
            .Add("availableTranslatedLanguage[]", Lang.PtBr)
            .AddMany("contentRating[]", options.ContentRatings)
            .Add("includes[]", "cover_art")
            .Add("limit", Math.Clamp(q.Limit, 1, 100))
            .Add("offset", Math.Max(0, q.Offset));

        if (!string.IsNullOrWhiteSpace(q.Text)) url.Add("title", q.Text.Trim());
        if (q.Type is { } t) url.AddMany("originalLanguage[]", t.OriginalLanguages());
        if (q.GenreIds is { Count: > 0 }) url.AddMany("includedTags[]", q.GenreIds).Add("includedTagsMode", "AND");
        if (q.Status is { Count: > 0 }) url.AddMany("status[]", q.Status.Select(MangaDexMapper.StatusParam));
        if (q.Ids is { Count: > 0 }) url.AddMany("ids[]", q.Ids);

        var (field, dir) = MangaDexMapper.SortParam(q.Sort, !string.IsNullOrWhiteSpace(q.Text));
        url.Add($"order[{field}]", dir);

        var res = await GetAsync<MdList<MdManga>>(url.ToString(), "Busca", "", ct);
        var items = res.Data.Where(m => !MangaDexMapper.IsAdult(m.Attributes.ContentRating)).Select(MangaDexMapper.ToSummary).ToList();
        return new PagedResult<MangaSummary>(items, res.Offset, res.Limit, res.Total);
    }

    public async Task<MangaDetails> GetMangaAsync(string mangaId, CancellationToken ct)
    {
        var url = new UrlBuilder($"manga/{Uri.EscapeDataString(mangaId)}")
            .Add("includes[]", "cover_art").Add("includes[]", "author").Add("includes[]", "artist");
        var res = await GetAsync<MdEntity<MdManga>>(url.ToString(), "Obra", mangaId, ct);
        if (MangaDexMapper.IsAdult(res.Data.Attributes.ContentRating))
            throw new ContentNotFoundException("Obra", mangaId); // conteúdo adulto nunca é servido
        return MangaDexMapper.ToDetails(res.Data);
    }

    public async Task<IReadOnlyList<ChapterSummary>> GetChaptersAsync(string mangaId, CancellationToken ct)
    {
        var result = new List<ChapterSummary>();
        var offset = 0;
        while (true)
        {
            var url = new UrlBuilder($"manga/{Uri.EscapeDataString(mangaId)}/feed")
                .Add("translatedLanguage[]", Lang.PtBr)
                .Add("translatedLanguage[]", Lang.Pt)
                .AddMany("contentRating[]", options.ContentRatings)
                .Add("includes[]", "scanlation_group")
                .Add("order[chapter]", "desc")
                .Add("limit", FeedPageSize)
                .Add("offset", offset);
            var page = await GetAsync<MdList<MdChapter>>(url.ToString(), "Obra", mangaId, ct);
            result.AddRange(page.Data.Where(MangaDexMapper.IsReadable).Select(c => MangaDexMapper.ToChapter(c, mangaId)));
            offset += page.Data.Count;
            if (page.Data.Count == 0 || offset >= page.Total || offset + FeedPageSize > MaxChapters) break;
        }
        return MangaDexMapper.MergeLanguages(result);
    }

    public async Task<ChapterSummary> GetChapterAsync(string chapterId, CancellationToken ct)
    {
        var url = new UrlBuilder($"chapter/{Uri.EscapeDataString(chapterId)}")
            .Add("includes[]", "scanlation_group").Add("includes[]", "manga");
        var res = await GetAsync<MdEntity<MdChapter>>(url.ToString(), "Capítulo", chapterId, ct);
        var lang = res.Data.Attributes.TranslatedLanguage;
        if (!string.Equals(lang, Lang.PtBr, StringComparison.OrdinalIgnoreCase) && !string.Equals(lang, Lang.Pt, StringComparison.OrdinalIgnoreCase))
            throw new ContentNotFoundException("Capítulo em português", chapterId); // regra do app: só português
        var mangaRel = res.Data.Relationships?.FirstOrDefault(r => r.Type == "manga");
        if (MangaDexMapper.IsAdult(MdJson.String(mangaRel?.Attributes, "contentRating")))
            throw new ContentNotFoundException("Capítulo", chapterId);
        return MangaDexMapper.ToChapter(res.Data);
    }

    public async Task<PageList> GetPagesAsync(string chapterId, bool dataSaver, CancellationToken ct)
    {
        var res = await GetAsync<MdAtHome>($"at-home/server/{Uri.EscapeDataString(chapterId)}", "Capítulo", chapterId, ct);
        var folder = dataSaver ? "data-saver" : "data";
        var files = dataSaver ? res.Chapter.DataSaver : res.Chapter.Data;
        var pages = files.Select(f => $"{res.BaseUrl}/{folder}/{res.Chapter.Hash}/{f}").ToList();
        return new PageList(chapterId, dataSaver, pages);
    }

    public async Task<IReadOnlyList<RecentChapter>> GetRecentAsync(ContentType type, int limit, CancellationToken ct)
    {
        var url = new UrlBuilder("chapter")
            .Add("translatedLanguage[]", Lang.PtBr)
            .AddMany("originalLanguage[]", type.OriginalLanguages())
            .AddMany("contentRating[]", options.ContentRatings)
            .Add("includes[]", "manga").Add("includes[]", "scanlation_group")
            .Add("order[readableAt]", "desc")
            .Add("limit", 60);
        var res = await GetAsync<MdList<MdChapter>>(url.ToString(), "Recentes", "", ct);

        var recent = res.Data.Where(MangaDexMapper.IsReadable)
            .Select(MangaDexMapper.ToRecent).OfType<RecentChapter>()
            .DistinctBy(r => r.Manga.Id)
            .Take(limit)
            .ToList();

        // O include de manga não traz capa: busca as capas numa única chamada.
        if (recent.Count > 0)
        {
            var covers = await SearchAsync(new MangaQuery(Ids: recent.Select(r => r.Manga.Id).ToList(), Limit: recent.Count), ct);
            var byId = covers.Items.ToDictionary(m => m.Id, m => m.CoverUrl);
            recent = recent.Select(r => r with { Manga = r.Manga with { CoverUrl = byId.GetValueOrDefault(r.Manga.Id) } }).ToList();
        }
        return recent;
    }

    public async Task<IReadOnlyList<Genre>> GetGenresAsync(CancellationToken ct)
    {
        var res = await GetAsync<MdList<MdTag>>("manga/tag", "Gêneros", "", ct);
        return res.Data
            .Where(t => t.Attributes.Group is "genre" or "theme")
            .Select(MangaDexMapper.ToGenre)
            .OrderBy(g => g.Name, StringComparer.Create(new System.Globalization.CultureInfo("pt-BR"), true))
            .ToList();
    }

    private async Task<T> GetAsync<T>(string relativeUrl, string resource, string id, CancellationToken ct)
    {
        HttpResponseMessage response;
        try
        {
            response = await http.GetAsync(relativeUrl, ct);
        }
        catch (HttpRequestException ex)
        {
            throw new ProviderException(Name, "falha de rede", null, ex);
        }

        using (response)
        {
            if (response.StatusCode == HttpStatusCode.NotFound) throw new ContentNotFoundException(resource, id);
            if (!response.IsSuccessStatusCode)
                throw new ProviderException(Name, $"HTTP {(int)response.StatusCode} em {relativeUrl.Split('?')[0]}", (int)response.StatusCode);

            return await response.Content.ReadFromJsonAsync<T>(MdJson.Options, ct)
                   ?? throw new ProviderException(Name, "resposta vazia");
        }
    }
}

/// <summary>Monta query strings com parâmetros repetidos (estilo PHP: ids[]=a&amp;ids[]=b).</summary>
internal sealed class UrlBuilder(string path)
{
    private readonly StringBuilder _sb = new(path);
    private bool _first = true;

    public UrlBuilder Add(string key, object value)
    {
        _sb.Append(_first ? '?' : '&').Append(Uri.EscapeDataString(key)).Append('=')
           .Append(Uri.EscapeDataString(Convert.ToString(value, System.Globalization.CultureInfo.InvariantCulture) ?? ""));
        _first = false;
        return this;
    }

    public UrlBuilder AddMany(string key, IEnumerable<string> values)
    {
        foreach (var v in values) Add(key, v);
        return this;
    }

    public override string ToString() => _sb.ToString();
}
