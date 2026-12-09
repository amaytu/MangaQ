using System.Net.Http.Json;
using System.Text.Json;
using System.Text.Json.Serialization;
using MangaQ.Core;

namespace MangaQ.Infrastructure.ComicVine;

public sealed class ComicVineOptions
{
    public const string Section = "ComicVine";
    /// <summary>Chave gratuita em https://comicvine.gamespot.com/api/ — sem chave, o enriquecedor fica desligado.</summary>
    public string? ApiKey { get; set; }
    public string BaseUrl { get; set; } = "https://comicvine.gamespot.com/api/";
}

/// <summary>
/// Enriquecimento de HQs via Comic Vine: editora, capa em alta e link.
/// Procura o "volume" (série) pelo título original e, se houver, pelo ano de início.
/// </summary>
public sealed class ComicVineEnricher(HttpClient http, ComicVineOptions options) : IMetadataEnricher
{
    public string Name => "ComicVine";

    public bool CanEnrich(MangaDetails manga) =>
        manga.Type == ContentType.Hq && !string.IsNullOrWhiteSpace(options.ApiKey);

    public async Task<Enrichment?> EnrichAsync(MangaDetails manga, CancellationToken ct)
    {
        var url = $"search/?api_key={Uri.EscapeDataString(options.ApiKey!)}&format=json&resources=volume&limit=10" +
                  $"&field_list=name,start_year,publisher,image,site_detail_url&query={Uri.EscapeDataString(manga.Title)}";
        using var response = await http.GetAsync(url, ct);
        if (!response.IsSuccessStatusCode) return null;

        var body = await response.Content.ReadFromJsonAsync<CvResponse>(JsonOptions, ct);
        var candidates = body?.Results ?? [];
        var match = candidates.FirstOrDefault(v => SameName(v.Name, manga.Title) && SameYear(v.StartYear, manga.Year))
                    ?? candidates.FirstOrDefault(v => SameName(v.Name, manga.Title));
        if (match is null) return null;

        return new Enrichment(
            Source: Name,
            Score: null,
            BannerUrl: null,
            CoverUrlHd: match.Image?.OriginalUrl,
            SiteUrl: match.SiteDetailUrl,
            Publisher: match.Publisher?.Name);
    }

    private static bool SameName(string? a, string b) =>
        a is not null && string.Equals(Normalize(a), Normalize(b), StringComparison.OrdinalIgnoreCase);

    private static bool SameYear(string? cvYear, int? year) =>
        year is null || (int.TryParse(cvYear, out var y) && Math.Abs(y - year.Value) <= 1);

    private static string Normalize(string s) =>
        new(s.Where(char.IsLetterOrDigit).ToArray());

    private static readonly JsonSerializerOptions JsonOptions = new(JsonSerializerDefaults.Web);

    private sealed record CvResponse([property: JsonPropertyName("results")] List<CvVolume>? Results);
    private sealed record CvVolume(
        [property: JsonPropertyName("name")] string? Name,
        [property: JsonPropertyName("start_year")] string? StartYear,
        [property: JsonPropertyName("publisher")] CvNamed? Publisher,
        [property: JsonPropertyName("image")] CvImage? Image,
        [property: JsonPropertyName("site_detail_url")] string? SiteDetailUrl);
    private sealed record CvNamed([property: JsonPropertyName("name")] string? Name);
    private sealed record CvImage([property: JsonPropertyName("original_url")] string? OriginalUrl);
}
