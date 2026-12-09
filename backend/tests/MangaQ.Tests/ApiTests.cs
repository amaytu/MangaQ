using System.Net;
using System.Text.Json;
using MangaQ.Core;
using Microsoft.AspNetCore.Mvc.Testing;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.DependencyInjection.Extensions;

namespace MangaQ.Tests;

/// <summary>Provedor em memória para testar a API sem rede.</summary>
internal sealed class InMemoryProvider : IContentProvider
{
    public string Name => "Fake";
    public int SearchCalls;

    private static readonly MangaDetails Manga = new(
        "m-1", "Shingeki no Kyojin", [], "Sinopse PT-BR", false, null, ContentType.Manga,
        ReadingDirection.RightToLeft, PubStatus.Completed, "Completo", 2009, ["Isayama"], ["Ação"],
        new ExternalLinks(null, null, null));

    private static readonly List<ChapterSummary> Chapters =
    [
        new("c1", "m-1", "1", null, null, "Cap. 1", "A", 20, null),
        new("c2", "m-1", "2", null, null, "Cap. 2", "A", 20, null),
        new("c2b", "m-1", "2", null, null, "Cap. 2", "B", 20, null),
        new("c3", "m-1", "3", null, null, "Cap. 3", "A", 20, null),
    ];

    public Task<PagedResult<MangaSummary>> SearchAsync(MangaQuery q, CancellationToken ct)
    {
        Interlocked.Increment(ref SearchCalls);
        var items = new List<MangaSummary> { new("m-1", "Shingeki no Kyojin", null, ContentType.Manga, PubStatus.Completed, 2009) };
        return Task.FromResult(new PagedResult<MangaSummary>(items, q.Offset, q.Limit, 1));
    }

    public Task<MangaDetails> GetMangaAsync(string id, CancellationToken ct) =>
        id == "m-1" ? Task.FromResult(Manga) : throw new ContentNotFoundException("Obra", id);

    public Task<IReadOnlyList<ChapterSummary>> GetChaptersAsync(string id, CancellationToken ct) =>
        Task.FromResult<IReadOnlyList<ChapterSummary>>(Chapters);

    public Task<ChapterSummary> GetChapterAsync(string id, CancellationToken ct) =>
        Task.FromResult(Chapters.Single(c => c.Id == id));

    public Task<PageList> GetPagesAsync(string id, bool dataSaver, CancellationToken ct) =>
        Task.FromResult(new PageList(id, dataSaver, ["https://x/1.png"]));

    public Task<IReadOnlyList<RecentChapter>> GetRecentAsync(ContentType type, int limit, CancellationToken ct) =>
        Task.FromResult<IReadOnlyList<RecentChapter>>([]);

    public Task<IReadOnlyList<Genre>> GetGenresAsync(CancellationToken ct) =>
        Task.FromResult<IReadOnlyList<Genre>>([new Genre("t-1", "Ação", "genre")]);
}

public class ApiTests(WebApplicationFactory<Program> factory) : IClassFixture<WebApplicationFactory<Program>>
{
    private readonly InMemoryProvider _provider = new();

    private HttpClient Client() => factory.WithWebHostBuilder(b => b.ConfigureServices(s =>
    {
        s.RemoveAll<IContentProvider>();
        s.AddSingleton<IContentProvider>(_provider);
        s.RemoveAll<IMetadataEnricher>(); // sem rede nos testes
    })).CreateClient();

    private static async Task<JsonElement> Json(HttpResponseMessage r) =>
        JsonDocument.Parse(await r.Content.ReadAsStringAsync()).RootElement;

    [Fact]
    public async Task Health_is_ok()
    {
        var r = await Client().GetAsync("/health");
        Assert.Equal(HttpStatusCode.OK, r.StatusCode);
    }

    [Fact]
    public async Task Manga_details_use_camelCase_and_string_enums()
    {
        var r = await Client().GetAsync("/api/v1/manga/m-1?enrich=false");
        r.EnsureSuccessStatusCode();
        var json = await Json(r);

        Assert.Equal("Shingeki no Kyojin", json.GetProperty("title").GetString());
        Assert.Equal("manga", json.GetProperty("type").GetString());
        Assert.Equal("rightToLeft", json.GetProperty("defaultDirection").GetString());
    }

    [Fact]
    public async Task Unknown_manga_returns_404_problem()
    {
        var r = await Client().GetAsync("/api/v1/manga/nao-existe");
        Assert.Equal(HttpStatusCode.NotFound, r.StatusCode);
        Assert.Equal("application/problem+json", r.Content.Headers.ContentType?.MediaType);
    }

    [Fact]
    public async Task Chapter_endpoint_returns_neighbours_from_same_scan()
    {
        var json = await Json(await Client().GetAsync("/api/v1/chapters/c3"));

        Assert.Equal("c2", json.GetProperty("previous").GetProperty("id").GetString());
        Assert.False(json.TryGetProperty("next", out _)); // null é omitido
        Assert.Equal("Shingeki no Kyojin", json.GetProperty("manga").GetProperty("title").GetString());
    }

    [Fact]
    public async Task Chapters_can_be_filtered_by_scan_and_sorted()
    {
        var json = await Json(await Client().GetAsync("/api/v1/manga/m-1/chapters?scan=B"));
        Assert.Equal(1, json.GetArrayLength());

        var asc = await Json(await Client().GetAsync("/api/v1/manga/m-1/chapters?order=asc"));
        Assert.Equal("c1", asc[0].GetProperty("id").GetString());
    }

    [Theory]
    [InlineData("/api/v1/manga?type=manga&sort=rating&status=completed&genre=t-1")]
    [InlineData("/api/v1/manga?type=Manga")]
    public async Task Search_accepts_filters(string url)
    {
        var r = await Client().GetAsync(url);
        r.EnsureSuccessStatusCode();
        var json = await Json(r);
        Assert.Equal(1, json.GetProperty("total").GetInt32());
        Assert.False(json.GetProperty("hasMore").GetBoolean());
    }

    [Theory]
    [InlineData("/api/v1/manga?type=novela")]
    [InlineData("/api/v1/manga?sort=aleatorio")]
    [InlineData("/api/v1/home?type=xyz")]
    public async Task Invalid_enum_values_return_400(string url)
    {
        var r = await Client().GetAsync(url);
        Assert.Equal(HttpStatusCode.BadRequest, r.StatusCode);
    }

    [Fact]
    public async Task Search_rejects_invalid_limit()
    {
        var r = await Client().GetAsync("/api/v1/manga?limit=500");
        Assert.Equal(HttpStatusCode.BadRequest, r.StatusCode);
    }

    [Fact]
    public async Task Genres_and_home_work()
    {
        var client = Client();
        Assert.Equal(HttpStatusCode.OK, (await client.GetAsync("/api/v1/genres")).StatusCode);
        var home = await Json(await client.GetAsync("/api/v1/home?type=manga"));
        Assert.Equal(1, home.GetProperty("popular").GetProperty("items").GetArrayLength());
    }

    [Fact]
    public async Task Pages_endpoint_returns_urls()
    {
        var json = await Json(await Client().GetAsync("/api/v1/chapters/c1/pages?dataSaver=true"));
        Assert.True(json.GetProperty("dataSaver").GetBoolean());
        Assert.Equal(1, json.GetProperty("pages").GetArrayLength());
    }
}
