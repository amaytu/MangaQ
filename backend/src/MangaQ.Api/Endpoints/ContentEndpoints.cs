using MangaQ.Core;
using Microsoft.AspNetCore.Mvc;

namespace MangaQ.Api.Endpoints;

/// <summary>API de conteúdo v1 — tudo em PT-BR, títulos no original.</summary>
public static class ContentEndpoints
{
    public static IEndpointRouteBuilder MapContentEndpoints(this IEndpointRouteBuilder app)
    {
        var api = app.MapGroup("/api/v1").WithTags("Conteúdo");

        api.MapGet("/home", Home)
            .WithSummary("Tela inicial: capítulos recentes em PT-BR e populares por tipo")
            .CacheOutput("short");

        api.MapGet("/manga", Search)
            .WithSummary("Busca/listagem de obras com tradução PT-BR (paginada)")
            .CacheOutput("short");

        api.MapGet("/manga/{id}", Manga)
            .WithSummary("Detalhes da obra (título original, sinopse PT-BR, gêneros traduzidos, nota)")
            .CacheOutput("short");

        api.MapGet("/manga/{id}/chapters", Chapters)
            .WithSummary("Capítulos PT-BR da obra, com filtro por scan e ordem")
            .CacheOutput("short");

        api.MapGet("/chapters/{id}", Chapter)
            .WithSummary("Capítulo + obra + anterior/próximo (preferindo a mesma scan)")
            .CacheOutput("short");

        api.MapGet("/chapters/{id}/pages", Pages)
            .WithSummary("URLs das páginas (servidor MangaDex@Home; expiram em ~15 min)");

        api.MapGet("/genres", Genres)
            .WithSummary("Gêneros e temas traduzidos para PT-BR (ids para o filtro de busca)")
            .CacheOutput("long");

        return app;
    }

    private static async Task<IResult> Home(ContentService svc, CancellationToken ct, [FromQuery] string type = "manga")
    {
        if (!TryEnum<ContentType>(type, out var t)) return Invalid("type", type);
        return Results.Ok(await svc.HomeAsync(t, ct));
    }

    private static async Task<IResult> Search(
        ContentService svc,
        CancellationToken ct,
        [FromQuery] string? q = null,
        [FromQuery] string? type = null,
        [FromQuery] string[]? genre = null,
        [FromQuery] string[]? status = null,
        [FromQuery] string sort = "popular",
        [FromQuery] int offset = 0,
        [FromQuery] int limit = 30)
    {
        if (limit is < 1 or > 100) return Results.Problem("limit deve estar entre 1 e 100.", statusCode: 400);
        if (offset is < 0 or > 10_000) return Results.Problem("offset deve estar entre 0 e 10000.", statusCode: 400);

        ContentType? typeValue = null;
        if (type is not null)
        {
            if (!TryEnum<ContentType>(type, out var t)) return Invalid("type", type);
            typeValue = t;
        }
        if (!TryEnum<SortOrder>(sort, out var sortValue)) return Invalid("sort", sort);
        var statusValues = new List<PubStatus>();
        foreach (var st in status ?? [])
        {
            if (!TryEnum<PubStatus>(st, out var v)) return Invalid("status", st);
            statusValues.Add(v);
        }

        var query = new MangaQuery(q, typeValue, genre, statusValues, sortValue, Offset: offset, Limit: limit);
        return Results.Ok(await svc.SearchAsync(query, ct));
    }

    private static async Task<IResult> Manga(string id, ContentService svc, CancellationToken ct, bool enrich = true) =>
        Results.Ok(await svc.MangaAsync(id, enrich, ct));

    private static async Task<IResult> Chapters(
        string id, ContentService svc, CancellationToken ct,
        [FromQuery] string order = "desc", [FromQuery] string? scan = null) =>
        Results.Ok(await svc.ChaptersAsync(id, newestFirst: !order.Equals("asc", StringComparison.OrdinalIgnoreCase), scan, ct));

    private static async Task<IResult> Chapter(string id, ContentService svc, CancellationToken ct) =>
        Results.Ok(await svc.ChapterAsync(id, ct));

    private static async Task<IResult> Pages(string id, ContentService svc, CancellationToken ct, bool dataSaver = false) =>
        Results.Ok(await svc.PagesAsync(id, dataSaver, ct));

    /// <summary>Enums na query string sem diferenciar maiúsculas (manga, Manga, MANGA).</summary>
    private static bool TryEnum<T>(string? value, out T result) where T : struct, Enum =>
        Enum.TryParse(value, ignoreCase: true, out result) && Enum.IsDefined(result);

    private static IResult Invalid(string param, string? value) =>
        Results.Problem($"Valor inválido para '{param}': {value}. Aceitos: {string.Join(", ", ValidValues(param))}.", statusCode: 400);

    private static IEnumerable<string> ValidValues(string param) => (param switch
    {
        "type" => Enum.GetNames<ContentType>(),
        "sort" => Enum.GetNames<SortOrder>(),
        _ => Enum.GetNames<PubStatus>(),
    }).Select(n => char.ToLowerInvariant(n[0]) + n[1..]);

    private static async Task<IResult> Genres(ContentService svc, CancellationToken ct) =>
        Results.Ok(await svc.GenresAsync(ct));
}
