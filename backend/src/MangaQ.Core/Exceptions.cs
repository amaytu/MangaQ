namespace MangaQ.Core;

/// <summary>Recurso inexistente na fonte (vira HTTP 404).</summary>
public sealed class ContentNotFoundException(string resource, string id)
    : Exception($"{resource} '{id}' não encontrado.")
{
    public string Resource { get; } = resource;
    public string Id { get; } = id;
}

/// <summary>A fonte externa falhou ou está indisponível (vira HTTP 502/503).</summary>
public sealed class ProviderException(string provider, string message, int? upstreamStatus = null, Exception? inner = null)
    : Exception($"{provider}: {message}", inner)
{
    public string Provider { get; } = provider;
    public int? UpstreamStatus { get; } = upstreamStatus;
    public bool IsRateLimited => UpstreamStatus == 429;
}
