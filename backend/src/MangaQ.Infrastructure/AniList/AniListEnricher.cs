using System.Net.Http.Json;
using System.Text.Json;
using System.Text.Json.Serialization;
using MangaQ.Core;

namespace MangaQ.Infrastructure.AniList;

public sealed class AniListOptions
{
    public const string Section = "AniList";
    public bool Enabled { get; set; } = true;
    public string Endpoint { get; set; } = "https://graphql.anilist.co";
}

/// <summary>
/// Enriquecimento via AniList (GraphQL, sem chave). Usa o ID "al" que a própria
/// MangaDex informa nos links da obra — correspondência exata, sem adivinhar por título.
/// Traz nota média, banner e capa em alta resolução.
/// </summary>
public sealed class AniListEnricher(HttpClient http, AniListOptions options) : IMetadataEnricher
{
    public string Name => "AniList";

    private const string Query = """
        query ($id: Int) {
          Media(id: $id, type: MANGA) {
            averageScore
            bannerImage
            siteUrl
            coverImage { extraLarge }
          }
        }
        """;

    public bool CanEnrich(MangaDetails manga) =>
        options.Enabled && int.TryParse(manga.Links.AniListId, out _);

    public async Task<Enrichment?> EnrichAsync(MangaDetails manga, CancellationToken ct)
    {
        var id = int.Parse(manga.Links.AniListId!);
        using var response = await http.PostAsJsonAsync(options.Endpoint, new { query = Query, variables = new { id } }, ct);
        if (!response.IsSuccessStatusCode) return null;

        var body = await response.Content.ReadFromJsonAsync<AlResponse>(JsonOptions, ct);
        var media = body?.Data?.Media;
        if (media is null) return null;

        return new Enrichment(
            Source: Name,
            Score: media.AverageScore,
            BannerUrl: media.BannerImage,
            CoverUrlHd: media.CoverImage?.ExtraLarge,
            SiteUrl: media.SiteUrl);
    }

    private static readonly JsonSerializerOptions JsonOptions = new(JsonSerializerDefaults.Web);

    private sealed record AlResponse([property: JsonPropertyName("data")] AlData? Data);
    private sealed record AlData([property: JsonPropertyName("Media")] AlMedia? Media);
    private sealed record AlMedia(int? AverageScore, string? BannerImage, string? SiteUrl, AlCover? CoverImage);
    private sealed record AlCover(string? ExtraLarge);
}
