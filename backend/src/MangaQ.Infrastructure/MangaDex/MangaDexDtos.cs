using System.Text.Json;
using System.Text.Json.Serialization;

namespace MangaQ.Infrastructure.MangaDex;

// DTOs da MangaDex API v5 — apenas os campos usados.
// Atenção: a API devolve [] em vez de {} para mapas vazios (description, links),
// por isso esses campos são JsonElement e lidos com MdJson.Map().

internal sealed record MdList<T>(
    [property: JsonPropertyName("result")] string Result,
    [property: JsonPropertyName("data")] List<T> Data,
    [property: JsonPropertyName("limit")] int Limit,
    [property: JsonPropertyName("offset")] int Offset,
    [property: JsonPropertyName("total")] int Total);

internal sealed record MdEntity<T>(
    [property: JsonPropertyName("result")] string Result,
    [property: JsonPropertyName("data")] T Data);

internal sealed record MdRelationship(
    [property: JsonPropertyName("id")] string Id,
    [property: JsonPropertyName("type")] string Type,
    [property: JsonPropertyName("attributes")] JsonElement? Attributes);

internal sealed record MdManga(
    [property: JsonPropertyName("id")] string Id,
    [property: JsonPropertyName("attributes")] MdMangaAttributes Attributes,
    [property: JsonPropertyName("relationships")] List<MdRelationship>? Relationships);

internal sealed record MdMangaAttributes(
    [property: JsonPropertyName("title")] JsonElement Title,
    [property: JsonPropertyName("altTitles")] List<JsonElement>? AltTitles,
    [property: JsonPropertyName("description")] JsonElement? Description,
    [property: JsonPropertyName("links")] JsonElement? Links,
    [property: JsonPropertyName("originalLanguage")] string? OriginalLanguage,
    [property: JsonPropertyName("status")] string? Status,
    [property: JsonPropertyName("year")] int? Year,
    [property: JsonPropertyName("contentRating")] string? ContentRating,
    [property: JsonPropertyName("tags")] List<MdTag>? Tags);

internal sealed record MdTag(
    [property: JsonPropertyName("id")] string Id,
    [property: JsonPropertyName("attributes")] MdTagAttributes Attributes);

internal sealed record MdTagAttributes(
    [property: JsonPropertyName("name")] JsonElement Name,
    [property: JsonPropertyName("group")] string Group);

internal sealed record MdChapter(
    [property: JsonPropertyName("id")] string Id,
    [property: JsonPropertyName("attributes")] MdChapterAttributes Attributes,
    [property: JsonPropertyName("relationships")] List<MdRelationship>? Relationships);

internal sealed record MdChapterAttributes(
    [property: JsonPropertyName("volume")] string? Volume,
    [property: JsonPropertyName("chapter")] string? Chapter,
    [property: JsonPropertyName("title")] string? Title,
    [property: JsonPropertyName("translatedLanguage")] string? TranslatedLanguage,
    [property: JsonPropertyName("externalUrl")] string? ExternalUrl,
    [property: JsonPropertyName("pages")] int Pages,
    [property: JsonPropertyName("readableAt")] DateTimeOffset? ReadableAt,
    [property: JsonPropertyName("publishAt")] DateTimeOffset? PublishAt);

internal sealed record MdAtHome(
    [property: JsonPropertyName("baseUrl")] string BaseUrl,
    [property: JsonPropertyName("chapter")] MdAtHomeChapter Chapter);

internal sealed record MdAtHomeChapter(
    [property: JsonPropertyName("hash")] string Hash,
    [property: JsonPropertyName("data")] List<string> Data,
    [property: JsonPropertyName("dataSaver")] List<string> DataSaver);

internal static class MdJson
{
    public static readonly JsonSerializerOptions Options = new(JsonSerializerDefaults.Web);

    /// <summary>Lê um objeto {chave: texto}; [] / null viram mapa vazio.</summary>
    public static IReadOnlyDictionary<string, string> Map(JsonElement? element)
    {
        var result = new Dictionary<string, string>();
        if (element is not { ValueKind: JsonValueKind.Object } obj) return result;
        foreach (var p in obj.EnumerateObject())
            if (p.Value.ValueKind == JsonValueKind.String && p.Value.GetString() is { } s)
                result[p.Name] = s;
        return result;
    }

    public static string? String(JsonElement? element, string property) =>
        element is { ValueKind: JsonValueKind.Object } obj
        && obj.TryGetProperty(property, out var v)
        && v.ValueKind == JsonValueKind.String
            ? v.GetString()
            : null;
}
