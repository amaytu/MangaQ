using MangaQ.Core;
using MangaQ.Infrastructure.AniList;
using MangaQ.Infrastructure.ComicVine;
using MangaQ.Infrastructure.Http;
using MangaQ.Infrastructure.MangaDex;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;

namespace MangaQ.Infrastructure;

public static class DependencyInjection
{
    /// <summary>Registra provedores de conteúdo, enriquecedores, cache e o ContentService.</summary>
    public static IServiceCollection AddMangaQContent(this IServiceCollection services, IConfiguration config)
    {
        var md = config.GetSection(MangaDexOptions.Section).Get<MangaDexOptions>() ?? new MangaDexOptions();
        var al = config.GetSection(AniListOptions.Section).Get<AniListOptions>() ?? new AniListOptions();
        var cv = config.GetSection(ComicVineOptions.Section).Get<ComicVineOptions>() ?? new ComicVineOptions();
        var cache = config.GetSection("Cache").Get<CacheOptions>() ?? new CacheOptions();
        services.AddSingleton(md).AddSingleton(al).AddSingleton(cv).AddSingleton(cache);

        services.AddMemoryCache(o => o.SizeLimit = null);

        // Um único limitador compartilhado por todas as chamadas à MangaDex.
        var mdLimiter = RateLimitHandler.PerSecond(md.RequestsPerSecond);

        var mangaDex = services.AddHttpClient<IContentProvider, MangaDexProvider>(c =>
        {
            c.BaseAddress = new Uri(md.BaseUrl);
            c.DefaultRequestHeaders.UserAgent.ParseAdd(md.UserAgent);
            c.Timeout = TimeSpan.FromSeconds(60);
        });
        // Ordem: resiliência por fora (retry/backoff/circuit breaker/timeout),
        // limitador por dentro — assim cada nova tentativa também respeita o limite.
        mangaDex.AddStandardResilienceHandler();
        mangaDex.AddHttpMessageHandler(() => new RateLimitHandler(mdLimiter));

        services.AddHttpClient<AniListEnricher>(c => c.Timeout = TimeSpan.FromSeconds(10));
        services.AddHttpClient<ComicVineEnricher>(c =>
        {
            c.BaseAddress = new Uri(cv.BaseUrl);
            c.DefaultRequestHeaders.UserAgent.ParseAdd(md.UserAgent); // Comic Vine bloqueia requisições sem UA
            c.Timeout = TimeSpan.FromSeconds(10);
        });
        services.AddTransient<IMetadataEnricher>(sp => sp.GetRequiredService<AniListEnricher>());
        services.AddTransient<IMetadataEnricher>(sp => sp.GetRequiredService<ComicVineEnricher>());

        services.AddScoped<ContentService>();
        return services;
    }
}
