using System.Net;
using System.Text;
using MangaQ.Core;
using MangaQ.Infrastructure.MangaDex;

namespace MangaQ.Tests;

/// <summary>HttpMessageHandler falso: responde por caminho e guarda as URLs pedidas.</summary>
internal sealed class FakeHandler(Func<HttpRequestMessage, (HttpStatusCode, string)> respond) : HttpMessageHandler
{
    public List<string> Requests { get; } = [];

    protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct)
    {
        Requests.Add(Uri.UnescapeDataString(request.RequestUri!.PathAndQuery));
        var (status, body) = respond(request);
        return Task.FromResult(new HttpResponseMessage(status)
        {
            Content = new StringContent(body, Encoding.UTF8, "application/json"),
            RequestMessage = request,
        });
    }

    public static string Fixture(string name) => File.ReadAllText(Path.Combine(AppContext.BaseDirectory, "Fixtures", name));
}

public class MangaDexProviderTests
{
    private static (MangaDexProvider, FakeHandler) Create(Func<HttpRequestMessage, (HttpStatusCode, string)> respond)
    {
        var handler = new FakeHandler(respond);
        var http = new HttpClient(handler) { BaseAddress = new Uri("https://api.mangadex.org/") };
        return (new MangaDexProvider(http, new MangaDexOptions()), handler);
    }

    [Fact]
    public async Task Maps_manga_with_best_known_title_portuguese_synopsis_and_translated_genres()
    {
        var (provider, _) = Create(_ => (HttpStatusCode.OK, FakeHandler.Fixture("manga.json")));

        var m = await provider.GetMangaAsync("m-1", CancellationToken.None);

        Assert.Equal("Attack on Titan", m.Title); // título principal = nome mais conhecido
        Assert.Equal("Humanos contra titãs.", m.Synopsis);
        Assert.False(m.SynopsisIsFallback);
        Assert.Equal(ContentType.Manga, m.Type);
        Assert.Equal(ReadingDirection.RightToLeft, m.DefaultDirection);
        Assert.Equal("Completo", m.StatusLabel);
        Assert.Equal(new[] { "Ação", "Monstros" }, m.Genres); // "format" fica de fora
        Assert.Equal(new[] { "Isayama Hajime" }, m.Authors);
        Assert.Equal("53390", m.Links.AniListId);
        Assert.Equal("https://uploads.mangadex.org/covers/m-1/cover.jpg.512.jpg", m.CoverUrl);
        Assert.Contains("Ataque dos Titãs", m.AltTitles);
    }

    [Fact]
    public async Task Tolerates_empty_maps_returned_as_arrays()
    {
        var (provider, _) = Create(_ => (HttpStatusCode.OK, FakeHandler.Fixture("manga_empty_maps.json")));

        var m = await provider.GetMangaAsync("m-2", CancellationToken.None);

        Assert.Equal("Saga", m.Title);
        Assert.Null(m.Synopsis);
        Assert.Equal(ContentType.Hq, m.Type);
        Assert.Null(m.Links.AniListId);
    }

    [Fact]
    public async Task Chapters_are_requested_in_ptbr_and_external_ones_are_skipped()
    {
        var (provider, handler) = Create(_ => (HttpStatusCode.OK, FakeHandler.Fixture("feed.json")));

        var chapters = await provider.GetChaptersAsync("m-1", CancellationToken.None);

        Assert.Contains("translatedLanguage[]=pt-br", handler.Requests.Single());
        Assert.Contains("translatedLanguage[]=pt&", handler.Requests.Single());
        Assert.Equal(new[] { "ch-2", "ch-1" }, chapters.Select(c => c.Id));
        Assert.Equal("Cap. 2 · O retorno", chapters[0].Label);
        Assert.Equal("Nova Aurora Scans", chapters[0].ScanGroup);
        Assert.Equal("Sem grupo", chapters[1].ScanGroup);
    }

    private static ChapterSummary Ch(string id, string? n, string lang, int day = 1, string group = "G") =>
        new(id, "m", n, null, null, "", group, 10, new DateTimeOffset(2026, 12, day, 0, 0, 0, TimeSpan.Zero), lang);

    [Fact]
    public void Pt_chapters_only_fill_gaps_left_by_ptbr_and_all_groups_are_kept()
    {
        var merged = MangaDexMapper.MergeLanguages([
            Ch("br-2a", "2", "pt-br", 3, "A"),
            Ch("br-2b", "2", "pt-br", 5, "B"),   // outro grupo, mesmo número: fica
            Ch("pt-2", "2", "pt"),               // já existe em pt-br: sai
            Ch("pt-3", "3", "pt"),               // só existe em pt: entra
            Ch("br-10", "10", "pt-br"),          // ordem numérica, não alfabética
            Ch("br-1.5", "1,5", "pt-br"),
        ]);

        Assert.Equal(new[] { "br-10", "pt-3", "br-2b", "br-2a", "br-1.5" }, merged.Select(c => c.Id));
    }

    [Fact]
    public async Task Search_always_filters_for_ptbr_and_maps_sort()
    {
        var (provider, handler) = Create(_ => (HttpStatusCode.OK, """{"result":"ok","data":[],"limit":30,"offset":0,"total":0}"""));

        await provider.SearchAsync(new MangaQuery("titan", ContentType.Manga, ["t-1"], [PubStatus.Completed], SortOrder.Popular), CancellationToken.None);

        var url = handler.Requests.Single();
        Assert.Contains("availableTranslatedLanguage[]=pt-br", url);
        Assert.Contains("originalLanguage[]=ja", url);
        Assert.Contains("includedTags[]=t-1", url);
        Assert.Contains("status[]=completed", url);
        Assert.Contains("order[relevance]=desc", url); // com texto, "populares" vira relevância
    }

    [Theory]
    [InlineData("pornographic")]
    [InlineData("erotica")]
    public async Task Adult_content_is_never_served(string rating)
    {
        var json = FakeHandler.Fixture("manga.json").Replace("\"suggestive\"", $"\"{rating}\"");
        var (provider, _) = Create(_ => (HttpStatusCode.OK, json));

        await Assert.ThrowsAsync<ContentNotFoundException>(() => provider.GetMangaAsync("m-1", CancellationToken.None));
    }

    [Fact]
    public async Task Not_found_becomes_domain_exception()
    {
        var (provider, _) = Create(_ => (HttpStatusCode.NotFound, "{}"));

        await Assert.ThrowsAsync<ContentNotFoundException>(() => provider.GetMangaAsync("x", CancellationToken.None));
    }

    [Fact]
    public async Task Upstream_errors_become_provider_exception()
    {
        var (provider, _) = Create(_ => (HttpStatusCode.TooManyRequests, "{}"));

        var ex = await Assert.ThrowsAsync<ProviderException>(() => provider.GetGenresAsync(CancellationToken.None));
        Assert.True(ex.IsRateLimited);
    }

    [Fact]
    public async Task Pages_build_at_home_urls()
    {
        var (provider, _) = Create(_ => (HttpStatusCode.OK,
            """{"result":"ok","baseUrl":"https://node.mangadex.network","chapter":{"hash":"h1","data":["1.png","2.png"],"dataSaver":["1.jpg","2.jpg"]}}"""));

        var full = await provider.GetPagesAsync("ch-1", dataSaver: false, CancellationToken.None);
        var saver = await provider.GetPagesAsync("ch-1", dataSaver: true, CancellationToken.None);

        Assert.Equal("https://node.mangadex.network/data/h1/1.png", full.Pages[0]);
        Assert.Equal("https://node.mangadex.network/data-saver/h1/2.jpg", saver.Pages[1]);
    }
}
