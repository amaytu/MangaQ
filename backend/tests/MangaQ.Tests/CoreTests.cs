using MangaQ.Core;

namespace MangaQ.Tests;

public class TitleResolverTests
{
    private static Dictionary<string, string> M(params (string k, string v)[] items) => items.ToDictionary(i => i.k, i => i.v);

    [Fact]
    public void Japanese_work_prefers_romanized_title_over_translations()
    {
        var title = M(("en", "Attack on Titan"));
        var alt = new[] { M(("ja", "進撃の巨人")), M(("ja-ro", "Shingeki no Kyojin")), M(("pt-br", "Ataque dos Titãs")) };

        Assert.Equal("Shingeki no Kyojin", TitleResolver.Resolve(title, alt, "ja"));
    }

    [Fact]
    public void Korean_work_uses_ko_ro()
    {
        var title = M(("en", "Solo Leveling"));
        var alt = new[] { M(("ko-ro", "Na Honjaman Level Up")) };

        Assert.Equal("Na Honjaman Level Up", TitleResolver.Resolve(title, alt, "ko"));
    }

    [Fact]
    public void Western_comic_keeps_original_language_title()
    {
        var title = M(("en", "Saga"));
        var alt = new[] { M(("pt-br", "Saga (tradução)")) };

        Assert.Equal("Saga", TitleResolver.Resolve(title, alt, "en"));
    }

    [Fact]
    public void Falls_back_to_main_title_when_no_romanized_exists()
    {
        var title = M(("en", "Kimetsu no Yaiba"));

        Assert.Equal("Kimetsu no Yaiba", TitleResolver.Resolve(title, [], "ja"));
    }

    [Fact]
    public void Never_returns_empty()
    {
        Assert.Equal("Sem título", TitleResolver.Resolve(new Dictionary<string, string>(), [], "ja"));
    }
}

public class ChapterNavigatorTests
{
    private static ChapterSummary C(string id, string? n, string scan) =>
        new(id, "m", n, null, null, PtBr.ChapterLabel(n, null), scan, 20, null);

    [Fact]
    public void Prefers_same_scan_group_for_neighbours()
    {
        var all = new[] { C("a1", "1", "A"), C("b2", "2", "B"), C("a2", "2", "A"), C("a3", "3", "A"), C("b3", "3", "B") };

        var (prev, next) = ChapterNavigator.Neighbours(all[3], all); // a3

        Assert.Equal("a2", prev?.Id);
        Assert.Null(next);
    }

    [Fact]
    public void Handles_decimal_chapters_and_gaps()
    {
        var all = new[] { C("1", "10", "A"), C("2", "10.5", "A"), C("3", "12", "A") };

        var (prev, next) = ChapterNavigator.Neighbours(all[1], all);

        Assert.Equal("1", prev?.Id);
        Assert.Equal("3", next?.Id);
    }

    [Fact]
    public void Sort_puts_newest_first_and_oneshots_last()
    {
        var sorted = ChapterNavigator.Sort([C("x", null, "A"), C("1", "1", "A"), C("2", "2", "A")]);

        Assert.Equal(new[] { "2", "1", "x" }, sorted.Select(c => c.Id));
    }
}

public class PtBrTests
{
    [Theory]
    [InlineData("Action", "Ação")]
    [InlineData("slice of life", "Cotidiano")]
    [InlineData("Unknown Tag", "Unknown Tag")]
    public void Translates_tags(string en, string pt) => Assert.Equal(pt, PtBr.Tag(en));

    [Fact]
    public void Chapter_label_in_portuguese()
    {
        Assert.Equal("Cap. 12 · O retorno", PtBr.ChapterLabel("12", "O retorno"));
        Assert.Equal("Oneshot", PtBr.ChapterLabel(null, null));
    }

    [Theory]
    [InlineData("ja", ContentType.Manga)]
    [InlineData("ko", ContentType.Manhwa)]
    [InlineData("zh-hk", ContentType.Manhua)]
    [InlineData("en", ContentType.Hq)]
    [InlineData(null, ContentType.Hq)]
    public void Content_type_from_original_language(string? lang, ContentType expected) =>
        Assert.Equal(expected, ContentTypes.FromLanguage(lang));
}
