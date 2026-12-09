using System.Text.Json;
using System.Text.Json.Serialization;
using System.Threading.RateLimiting;
using MangaQ.Api.Endpoints;
using MangaQ.Core;
using MangaQ.Infrastructure;
using Microsoft.AspNetCore.Diagnostics;

var builder = WebApplication.CreateBuilder(args);

builder.Services.AddMangaQContent(builder.Configuration);

builder.Services.ConfigureHttpJsonOptions(o =>
{
    o.SerializerOptions.PropertyNamingPolicy = JsonNamingPolicy.CamelCase;
    o.SerializerOptions.Converters.Add(new JsonStringEnumConverter(JsonNamingPolicy.CamelCase));
    o.SerializerOptions.DefaultIgnoreCondition = JsonIgnoreCondition.WhenWritingNull;
});

builder.Services.AddOpenApi();
builder.Services.AddProblemDetails();
builder.Services.AddHealthChecks();
builder.Services.AddOutputCache(o =>
{
    o.AddBasePolicy(p => p.Expire(TimeSpan.FromSeconds(30)));
    o.AddPolicy("short", p => p.Expire(TimeSpan.FromMinutes(2)).SetVaryByQuery("*"));
    o.AddPolicy("long", p => p.Expire(TimeSpan.FromHours(1)).SetVaryByQuery("*"));
});
builder.Services.AddCors(o => o.AddDefaultPolicy(p => p.AllowAnyOrigin().AllowAnyHeader().WithMethods("GET")));

// Proteção contra abuso: 120 requisições por minuto por IP.
builder.Services.AddRateLimiter(o =>
{
    o.RejectionStatusCode = StatusCodes.Status429TooManyRequests;
    o.GlobalLimiter = PartitionedRateLimiter.Create<HttpContext, string>(ctx =>
        RateLimitPartition.GetFixedWindowLimiter(
            ctx.Connection.RemoteIpAddress?.ToString() ?? "anon",
            _ => new FixedWindowRateLimiterOptions { PermitLimit = 120, Window = TimeSpan.FromMinutes(1), QueueLimit = 0 }));
});

var app = builder.Build();

// Erros de domínio -> ProblemDetails com o status HTTP certo.
app.UseExceptionHandler(handler => handler.Run(async ctx =>
{
    var ex = ctx.Features.Get<IExceptionHandlerFeature>()?.Error;
    var (status, title) = ex switch
    {
        ContentNotFoundException => (StatusCodes.Status404NotFound, "Não encontrado"),
        ProviderException { IsRateLimited: true } => (StatusCodes.Status503ServiceUnavailable, "Fonte sobrecarregada, tente em instantes"),
        ProviderException => (StatusCodes.Status502BadGateway, "Falha na fonte de conteúdo"),
        BadHttpRequestException => (StatusCodes.Status400BadRequest, "Requisição inválida"),
        _ => (StatusCodes.Status500InternalServerError, "Erro inesperado"),
    };
    ctx.Response.StatusCode = status;
    await Results.Problem(
        title: title,
        detail: status == 500 ? null : ex?.Message,
        statusCode: status).ExecuteAsync(ctx);
}));

app.UseCors();
app.UseRateLimiter();
app.UseOutputCache();

app.MapOpenApi(); // /openapi/v1.json
app.MapHealthChecks("/health");
app.MapGet("/", () => Results.Redirect("/openapi/v1.json")).ExcludeFromDescription();
app.MapContentEndpoints();

app.Run();

/// <summary>Exposto para os testes de integração (WebApplicationFactory).</summary>
public partial class Program;
