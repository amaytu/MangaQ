package br.com.mangaq.data.model

import br.com.mangaq.data.api.ChapterDto
import br.com.mangaq.data.api.LANG_PT_BR
import br.com.mangaq.data.api.MangaAttributes
import br.com.mangaq.data.api.MangaDto
import br.com.mangaq.data.api.RelationshipDto
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Tipo de obra, deduzido do idioma original. Define o modo de leitura padrão. */
enum class ContentType(val label: String, val originalLanguages: List<String>) {
    MANGA("Mangás", listOf("ja")),
    MANHWA("Manhwas", listOf("ko")),
    MANHUA("Manhuas", listOf("zh", "zh-hk")),
    HQ("HQs", listOf("en", "fr", "es", "it", "pt-br", "pt", "de"));

    companion object {
        /** Tipos exibidos no app: só mangás e manhwas. */
        val VISIBLE = listOf(MANGA, MANHWA)
        val SUPPORTED_LANGUAGES = MANGA.originalLanguages + MANHWA.originalLanguages

        fun fromLanguage(lang: String): ContentType =
            entries.firstOrNull { lang in it.originalLanguages } ?: HQ
    }
}

/** Sentido de leitura. */
enum class ReadingDirection { LEFT_TO_RIGHT, RIGHT_TO_LEFT, VERTICAL }

fun ContentType.defaultDirection(): ReadingDirection = when (this) {
    ContentType.MANGA -> ReadingDirection.RIGHT_TO_LEFT
    ContentType.MANHWA, ContentType.MANHUA -> ReadingDirection.VERTICAL
    ContentType.HQ -> ReadingDirection.LEFT_TO_RIGHT
}

data class Manga(
    val id: String,
    /** Título ORIGINAL (romanizado). Nunca traduzido. */
    val title: String,
    val synopsis: String?,
    /** true quando não havia sinopse em PT-BR e caímos para inglês. */
    val synopsisIsFallback: Boolean,
    val coverUrl: String?,
    val type: ContentType,
    val status: String?,
    val year: Int?,
    val authors: List<String>,
    val tags: List<String>,
    /** Formato de webtoon/tira longa (não é HQ tradicional). */
    val isWebtoon: Boolean = false,
    /** erotica/pornographic: nunca exibido. */
    val isAdult: Boolean = false,
)

data class Chapter(
    val id: String,
    val mangaId: String?,
    val number: String?,
    val volume: String?,
    val title: String?,
    val scanGroup: String,
    val pages: Int,
    val readableAt: String?,
    /** "pt-br" ou "pt" (scan brasileira que marcou o idioma só como português). */
    val language: String = "pt-br",
) {
    val numberValue: Float? get() = number?.replace(',', '.')?.toFloatOrNull()
    val label: String
        get() = buildString {
            append(if (number != null) "Cap. $number" else "Oneshot")
            if (!title.isNullOrBlank()) append(" · ").append(title)
        }
}

/** Capítulo recente com a obra embutida (tela inicial). */
data class RecentChapter(val chapter: Chapter, val mangaTitle: String, val mangaId: String, val coverUrl: String?)

// ---------------------------------------------------------------------------
// Título original
// ---------------------------------------------------------------------------

object TitleResolver {
    private val romanizedKey = mapOf("ja" to "ja-ro", "ko" to "ko-ro", "zh" to "zh-ro", "zh-hk" to "zh-ro")
    private val asianLanguages = romanizedKey.keys

    /**
     * Regra: o nome MAIS CONHECIDO da obra = título principal da MangaDex
     * (ex.: "Tokyo Ghoul", "Solo Leveling", "Vinland Saga", "Oyasumi Punpun").
     * Só quando não há título principal: romanizado ("ja-ro"/"ko-ro"/"zh-ro") ou
     * o título no idioma original.
     */
    fun resolve(title: Map<String, String>, altTitles: List<Map<String, String>>, originalLanguage: String): String {
        title["en"]?.takeIf { it.isNotBlank() }?.let { return it }
        title.values.firstOrNull { it.isNotBlank() }?.let { return it }
        val all = listOf(title) + altTitles
        romanizedKey[originalLanguage]?.let { key ->
            all.firstNotNullOfOrNull { it[key]?.takeIf(String::isNotBlank) }?.let { return it }
        }
        if (originalLanguage !in asianLanguages) {
            all.firstNotNullOfOrNull { it[originalLanguage]?.takeIf(String::isNotBlank) }?.let { return it }
        }
        return altTitles.firstNotNullOfOrNull { it["en"] } ?: "Sem título"
    }

    fun resolve(attrs: MangaAttributes) = resolve(attrs.title, attrs.altTitles, attrs.originalLanguage)

    /** Mesma regra, para quando a obra vem como relationship (attributes em JsonObject). */
    fun resolve(json: JsonObject): String {
        val title = (json["title"] as? JsonObject)?.let(this::stringMap) ?: emptyMap()
        val alt = (json["altTitles"] as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { (it as? JsonObject)?.let(this::stringMap) } ?: emptyList()
        val lang = json["originalLanguage"]?.jsonPrimitive?.contentOrNull ?: "ja"
        return resolve(title, alt, lang)
    }

    private fun stringMap(o: JsonObject) =
        o.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }.toMap()
}

// ---------------------------------------------------------------------------
// Tradução de gêneros/status para PT-BR (a API devolve em inglês)
// ---------------------------------------------------------------------------

object PtBr {
    private val tags = mapOf(
        "Action" to "Ação", "Adventure" to "Aventura", "Comedy" to "Comédia", "Drama" to "Drama",
        "Fantasy" to "Fantasia", "Horror" to "Terror", "Mystery" to "Mistério", "Romance" to "Romance",
        "Sci-Fi" to "Ficção científica", "Slice of Life" to "Cotidiano", "Sports" to "Esportes",
        "Thriller" to "Suspense", "Psychological" to "Psicológico", "Tragedy" to "Tragédia",
        "Historical" to "Histórico", "Isekai" to "Isekai", "Martial Arts" to "Artes marciais",
        "Magic" to "Magia", "Mecha" to "Mecha", "Medical" to "Medicina", "Military" to "Militar",
        "Music" to "Música", "Superhero" to "Super-herói", "School Life" to "Vida escolar",
        "Supernatural" to "Sobrenatural", "Crime" to "Crime", "Philosophical" to "Filosófico",
        "Survival" to "Sobrevivência", "Monsters" to "Monstros", "Demons" to "Demônios",
        "Vampires" to "Vampiros", "Zombies" to "Zumbis", "Cooking" to "Culinária",
        "Post-Apocalyptic" to "Pós-apocalíptico", "Time Travel" to "Viagem no tempo",
        "Reincarnation" to "Reencarnação", "Video Games" to "Videogames", "Web Comic" to "Webcomic",
        "Long Strip" to "Tira longa", "Full Color" to "Colorido", "Oneshot" to "One-shot",
        "Award Winning" to "Premiado", "Adaptation" to "Adaptação", "Anthology" to "Antologia",
    )

    fun tag(en: String) = tags[en] ?: en

    fun status(s: String?) = when (s) {
        "ongoing" -> "Em andamento"
        "completed" -> "Completo"
        "hiatus" -> "Em hiato"
        "cancelled" -> "Cancelado"
        else -> null
    }
}

// ---------------------------------------------------------------------------
// Mapeadores DTO -> domínio
// ---------------------------------------------------------------------------

private fun coverUrl(mangaId: String, rels: List<RelationshipDto>, size: Int = 256): String? {
    val file = rels.firstOrNull { it.type == "cover_art" }
        ?.attributes?.get("fileName")?.jsonPrimitive?.contentOrNull ?: return null
    return "https://uploads.mangadex.org/covers/$mangaId/$file.$size.jpg"
}

fun MangaDto.toDomain(): Manga {
    val a = attributes
    val desc = (a.description as? JsonObject)
        ?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }?.toMap().orEmpty()
    val ptSynopsis = desc[LANG_PT_BR]?.takeIf { it.isNotBlank() }
    val fallback = desc["en"]?.takeIf { it.isNotBlank() }
    return Manga(
        id = id,
        title = TitleResolver.resolve(a),
        synopsis = ptSynopsis ?: fallback,
        synopsisIsFallback = ptSynopsis == null && fallback != null,
        coverUrl = coverUrl(id, relationships),
        type = ContentType.fromLanguage(a.originalLanguage),
        status = PtBr.status(a.status),
        year = a.year,
        authors = relationships.filter { it.type == "author" || it.type == "artist" }
            .mapNotNull { it.attributes?.get("name")?.jsonPrimitive?.contentOrNull }
            .distinct(),
        tags = a.tags.filter { it.attributes.group == "genre" || it.attributes.group == "theme" }
            .mapNotNull { it.attributes.name["en"] }
            .map(PtBr::tag),
        isWebtoon = a.tags.any { it.attributes.name["en"] in WEBTOON_TAGS },
        isAdult = a.contentRating in br.com.mangaq.data.api.BLOCKED_RATINGS,
    )
}

fun ChapterDto.toDomain(): Chapter = Chapter(
    id = id,
    mangaId = relationships.firstOrNull { it.type == "manga" }?.id,
    number = attributes.chapter,
    volume = attributes.volume,
    title = attributes.title,
    // capítulos feitos em parceria têm mais de um grupo; sem grupo = enviado por usuário
    scanGroup = relationships.filter { it.type == "scanlation_group" }
        .mapNotNull { it.attributes?.get("name")?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank) }
        .distinct().joinToString(" & ").ifBlank { "Sem grupo" },
    pages = attributes.pages,
    readableAt = attributes.readableAt,
    language = attributes.translatedLanguage.ifBlank { "pt-br" },
)

/** Tags de formato que indicam webtoon (ficam fora da aba HQs). */
val WEBTOON_TAGS = setOf("Long Strip", "Web Comic")

/** Capítulo recente: precisa de includes[]=manga para ter o título. */
fun ChapterDto.toRecent(): RecentChapter? {
    val mangaRel = relationships.firstOrNull { it.type == "manga" } ?: return null
    val rating = mangaRel.attributes?.get("contentRating")?.jsonPrimitive?.contentOrNull
    if (rating in br.com.mangaq.data.api.BLOCKED_RATINGS) return null
    val title = mangaRel.attributes?.let { TitleResolver.resolve(it) } ?: return null
    return RecentChapter(toDomain(), title, mangaRel.id, coverUrl = null)
}

/** Capítulos hospedados fora da MangaDex (externalUrl) não têm páginas: ficam de fora. */
fun ChapterDto.isReadable() = attributes.externalUrl == null && attributes.pages > 0

// ---------------------------------------------------------------------------
// Filtros de Explorar
// ---------------------------------------------------------------------------

enum class SortOrder(val label: String, val param: String, val dir: String) {
    POPULAR("Mais populares", "followedCount", "desc"),
    UPDATED("Atualizados recentemente", "latestUploadedChapter", "desc"),
    NEW("Novidades", "createdAt", "desc"),
    RATING("Melhor avaliados", "rating", "desc"),
    TITLE("Título (A–Z)", "title", "asc"),
}

enum class PubStatus(val label: String, val param: String) {
    ONGOING("Em andamento", "ongoing"),
    COMPLETED("Completo", "completed"),
    HIATUS("Em hiato", "hiatus"),
    CANCELLED("Cancelado", "cancelled"),
}

data class Genre(val id: String, val name: String, val group: String)

data class MangaFilter(
    val query: String = "",
    val type: ContentType? = null,
    val genres: Set<String> = emptySet(),
    val status: Set<PubStatus> = emptySet(),
    val sort: SortOrder = SortOrder.POPULAR,
) {
    val activeCount get() = genres.size + status.size + (if (sort != SortOrder.POPULAR) 1 else 0)
}
