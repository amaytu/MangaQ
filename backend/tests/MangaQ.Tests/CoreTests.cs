using MangaQ.Core;

namespace MangaQ.Tests;

public class TitleResolverTests
{
    private static Dictionary<string, string> M(params (string k, string v)[] items) => items.ToDictionary(i => i.k, i => i.v);

    [Fact]
    public void Uses_the_best_known_main_title()
    {
        var title = M(("en", "Tokyo Ghoul"));
        var alt = new[] { M(("ja", "東京喰種")), M(("ja-ro", "Toukyou Ghoul")) };

        Assert.Equal("Tokyo Ghoul", TitleResolver.Resolve(title, alt, "ja"));
    }

    [Fact]
    public void Korean_work_uses_main_title_not_romanization()
    {
        var title = M(("en", "Solo Leveling"));
        var alt = new[] { M(("ko-ro", "Na Honjaman Level Up")) };

        Assert.Equal("Solo Leveling", TitleResolver.Resolve(title, alt, "ko"));
    }

    [Fact]
    public void Main_title_may_be_romanized_when_that_is_the_famous_name()
    {
        var title = M(("ja-ro", "Oyasumi Punpun"));
        var alt = new[] { M(("en", "Goodnight Punpun")) };

        Assert.Equal("Oyasumi Punpun", TitleResolver.Resolve(title, alt, "ja"));
    }

    [Fact]
    public void Falls_back_to_romanized_without_main_title()
    {
        var alt = new[] { M(("ja-ro", "Shingeki no Kyojin")) };

        Assert.Equal("Shingeki no Kyojin", TitleResolver.Resolve(new Dictionary<string, string>(), alt, "ja"));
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
