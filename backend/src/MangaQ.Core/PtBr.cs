namespace MangaQ.Core;

/// <summary>Traduções de gêneros e situação (as fontes devolvem em inglês).</summary>
public static class PtBr
{
    private static readonly Dictionary<string, string> Tags = new(StringComparer.OrdinalIgnoreCase)
    {
        ["Action"] = "Ação", ["Adventure"] = "Aventura", ["Comedy"] = "Comédia", ["Drama"] = "Drama",
        ["Fantasy"] = "Fantasia", ["Horror"] = "Terror", ["Mystery"] = "Mistério", ["Romance"] = "Romance",
        ["Sci-Fi"] = "Ficção científica", ["Slice of Life"] = "Cotidiano", ["Sports"] = "Esportes",
        ["Thriller"] = "Suspense", ["Psychological"] = "Psicológico", ["Tragedy"] = "Tragédia",
        ["Historical"] = "Histórico", ["Isekai"] = "Isekai", ["Martial Arts"] = "Artes marciais",
        ["Magic"] = "Magia", ["Mecha"] = "Mecha", ["Medical"] = "Medicina", ["Military"] = "Militar",
        ["Music"] = "Música", ["Superhero"] = "Super-herói", ["School Life"] = "Vida escolar",
        ["Supernatural"] = "Sobrenatural", ["Crime"] = "Crime", ["Philosophical"] = "Filosófico",
        ["Survival"] = "Sobrevivência", ["Monsters"] = "Monstros", ["Demons"] = "Demônios",
        ["Vampires"] = "Vampiros", ["Zombies"] = "Zumbis", ["Cooking"] = "Culinária",
        ["Post-Apocalyptic"] = "Pós-apocalíptico", ["Time Travel"] = "Viagem no tempo",
        ["Reincarnation"] = "Reencarnação", ["Video Games"] = "Videogames", ["Web Comic"] = "Webcomic",
        ["Long Strip"] = "Tira longa", ["Full Color"] = "Colorido", ["Oneshot"] = "One-shot",
        ["Award Winning"] = "Premiado", ["Adaptation"] = "Adaptação", ["Anthology"] = "Antologia",
        ["Aliens"] = "Alienígenas", ["Animals"] = "Animais", ["Delinquents"] = "Delinquentes",
        ["Ghosts"] = "Fantasmas", ["Gyaru"] = "Gyaru", ["Mafia"] = "Máfia", ["Ninja"] = "Ninja",
        ["Office Workers"] = "Escritório", ["Police"] = "Polícia", ["Samurai"] = "Samurai",
        ["Traditional Games"] = "Jogos tradicionais", ["Villainess"] = "Vilã", ["Virtual Reality"] = "Realidade virtual",
        ["Wuxia"] = "Wuxia", ["Magical Girls"] = "Garotas mágicas", ["Harem"] = "Harém",
        ["Reverse Harem"] = "Harém reverso", ["Genderswap"] = "Troca de gênero", ["Girls' Love"] = "Girls' Love",
        ["Boys' Love"] = "Boys' Love", ["Crossdressing"] = "Crossdressing", ["Incest"] = "Incesto",
        ["Loli"] = "Loli", ["Shota"] = "Shota", ["Sexual Violence"] = "Violência sexual", ["Gore"] = "Gore",
    };

    public static string Tag(string english) => Tags.TryGetValue(english, out var pt) ? pt : english;

    public static string StatusLabel(PubStatus status) => status switch
    {
        PubStatus.Ongoing => "Em andamento",
        PubStatus.Completed => "Completo",
        PubStatus.Hiatus => "Em hiato",
        PubStatus.Cancelled => "Cancelado",
        _ => status.ToString(),
    };

    public static string ChapterLabel(string? number, string? title)
    {
        var label = number is null ? "Oneshot" : $"Cap. {number}";
        return string.IsNullOrWhiteSpace(title) ? label : $"{label} · {title}";
    }
}
