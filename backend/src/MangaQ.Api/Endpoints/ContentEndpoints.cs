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

    private static async Task<IResult> Home(ContentService svc, CancellationToken ct, ContentType type = ContentType.Manga) =>
        Results.Ok(await svc.HomeAsync(type, ct));

    private static async Task<IResult> Search(
        ContentService svc,
        CancellationToken ct,
        [FromQuery] string? q = null,
        [FromQuery] ContentType? type = null,
        [FromQuery] string[]? genre = null,
        [FromQuery] PubStatus[]? status = null,
        [FromQuery] SortOrder sort = SortOrder.Popular,
        [FromQuery] int offset = 0,
        [FromQuery] int limit = 30)
    {
        if (limit is < 1 or > 100) return Results.Problem("limit deve estar entre 1 e 100.", statusCode: 400);
        if (offset is < 0 or > 10_000) return Results.Problem("offset deve estar entre 0 e 10000.", statusCode: 400);

        var query = new MangaQuery(q, type, genre, status, sort, Offset: offset, Limit: limit);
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

    private static async Task<IResult> Genres(ContentService svc, CancellationToken ct) =>
        Results.Ok(await svc.GenresAsync(ct));
}
