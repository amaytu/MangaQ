using System.Threading.RateLimiting;

namespace MangaQ.Infrastructure.Http;

/// <summary>
/// Limita as chamadas de saída para respeitar o limite da fonte (ex.: MangaDex ~5 req/s).
/// As requisições excedentes esperam na fila em vez de falhar.
/// </summary>
public sealed class RateLimitHandler(RateLimiter limiter) : DelegatingHandler
{
    protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct)
    {
        using var lease = await limiter.AcquireAsync(1, ct);
        if (!lease.IsAcquired)
            return new HttpResponseMessage(System.Net.HttpStatusCode.TooManyRequests) { RequestMessage = request };
        return await base.SendAsync(request, ct);
    }

    public static RateLimiter PerSecond(int permits) => new TokenBucketRateLimiter(new TokenBucketRateLimiterOptions
    {
        TokenLimit = permits,
        TokensPerPeriod = permits,
        ReplenishmentPeriod = TimeSpan.FromSeconds(1),
        QueueLimit = 500,
        QueueProcessingOrder = QueueProcessingOrder.OldestFirst,
        AutoReplenishment = true,
    });
}
