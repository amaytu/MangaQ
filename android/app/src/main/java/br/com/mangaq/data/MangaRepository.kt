package br.com.mangaq.data

import br.com.mangaq.data.api.MangaDexApi
import br.com.mangaq.data.model.Chapter
import br.com.mangaq.data.model.Genre
import br.com.mangaq.data.model.MangaFilter
import br.com.mangaq.data.model.PtBr
import br.com.mangaq.data.model.SortOrder
import br.com.mangaq.data.model.ContentType
import br.com.mangaq.data.model.Manga
import br.com.mangaq.data.model.RecentChapter
import br.com.mangaq.data.model.isReadable
import br.com.mangaq.data.model.toDomain
import br.com.mangaq.data.model.toRecent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Page<T>(val items: List<T>, val hasMore: Boolean)

/**
 * Único ponto de acesso à MangaDex. Todas as chamadas de capítulo usam pt-br
 * (default dos parâmetros em MangaDexApi), então a UI nunca vê outro idioma.
 */
class MangaRepository(private val api: MangaDexApi) {

    /** "Mais lidos": obras mais seguidas na fonte, com tradução PT-BR. */
    suspend fun mostRead(type: ContentType, offset: Int = 0): Page<Manga> = io {
        val r = api.searchManga(originalLanguages = type.originalLanguages, offset = offset)
        Page(r.data.map { it.toDomain() }.safe(), hasMore = r.offset + r.data.size < r.total)
    }

    /** Bloqueio fixo de conteúdo adulto (mesmo que a fonte devolva por engano). */
    private fun List<Manga>.safe() = filterNot { it.isAdult }

    /** Busca paginada com filtros. Com texto e ordem padrão, ordena por relevância. */
    suspend fun search(filter: MangaFilter, offset: Int = 0): Page<Manga> = io {
        val order = if (filter.query.isNotBlank() && filter.sort == SortOrder.POPULAR) mapOf("order[relevance]" to "desc")
        else mapOf("order[${filter.sort.param}]" to filter.sort.dir)
        val r = api.searchManga(
            title = filter.query.ifBlank { null },
            originalLanguages = filter.type?.originalLanguages ?: ContentType.SUPPORTED_LANGUAGES,
            includedTags = filter.genres.toList().ifEmpty { null },
            status = filter.status.map { it.param }.ifEmpty { null },
            order = order,
            offset = offset,
        )
        Page(r.data.map { it.toDomain() }.safe(), hasMore = r.offset + r.data.size < r.total)
    }

    private var genreCache: List<Genre>? = null

    /** Gêneros e temas, traduzidos para PT-BR e em ordem alfabética. */
    suspend fun genres(): List<Genre> = genreCache ?: io {
        api.getTags().data
            .filter { it.attributes.group == "genre" || it.attributes.group == "theme" }
            .map { Genre(it.id, PtBr.tag(it.attributes.name["en"] ?: "?"), it.attributes.group) }
            .sortedBy { it.name }
    }.also { genreCache = it }

    suspend fun byIds(ids: List<String>): List<Manga> = io {
        if (ids.isEmpty()) emptyList()
        else ids.chunked(100).flatMap { chunk ->
            api.searchManga(ids = chunk, limit = chunk.size).data.map { it.toDomain() }.safe()
        }
    }

    suspend fun manga(id: String): Manga = io {
        api.getManga(id).data.toDomain().also {
            if (it.isAdult) throw BlockedContentException()
        }
    }

    /** Todos os capítulos PT-BR da obra (pagina de 100 em 100). */
    suspend fun chapters(mangaId: String): List<Chapter> = io {
        val result = mutableListOf<Chapter>()
        var offset = 0
        do {
            val page = api.getMangaFeed(mangaId, offset = offset)
            result += page.data.filter { it.isReadable() }.map { it.toDomain() }
            offset += page.limit
        } while (offset < page.total && offset < 2000)
        result
    }

    /** Lançamentos da semana: obras com capítulo novo em PT-BR nos últimos 7 dias (um card por obra). */
    suspend fun weekReleases(type: ContentType): List<RecentChapter> = io {
        val since = java.time.Instant.now().minus(java.time.Duration.ofDays(7))
        val recent = api.getRecentChapters(originalLanguages = type.originalLanguages, limit = 100)
            .data.filter { it.isReadable() }
            .mapNotNull { it.toRecent() }
            .filter { r -> r.chapter.readableAt?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant() >= since }.getOrNull() } ?: false }
            .distinctBy { it.mangaId }
            .take(30)
        val mangas = byIds(recent.map { it.mangaId }).associateBy { it.id } // já sem conteúdo adulto
        recent.filter { it.mangaId in mangas }.map { it.copy(coverUrl = mangas[it.mangaId]?.coverUrl) }
    }

    suspend fun chapter(id: String): Chapter = io { api.getChapter(id).data.toDomain() }

    private val coverCache = mutableMapOf<String, Map<String, String>>()

    /**
     * Capa de cada volume ("1" -> url). Quando há várias capas para o mesmo volume
     * (edições de países diferentes), prefere a do idioma original da obra.
     */
    suspend fun volumeCovers(mangaId: String, originalLocale: String): Map<String, String> =
        coverCache[mangaId] ?: io {
            api.getCovers(mangaId).data
                .filter { !it.attributes.volume.isNullOrBlank() }
                .groupBy { it.attributes.volume!!.trim() }
                .mapValues { (_, covers) ->
                    val c = covers.firstOrNull { it.attributes.locale == originalLocale } ?: covers.first()
                    "https://uploads.mangadex.org/covers/$mangaId/${c.attributes.fileName}.256.jpg"
                }
        }.also { coverCache[mangaId] = it }

    /** URLs das páginas. dataSaver = imagens comprimidas (economia de dados). */
    suspend fun pageUrls(chapterId: String, dataSaver: Boolean): List<String> = io {
        val r = api.getAtHome(chapterId)
        if (dataSaver) r.chapter.dataSaver.map { "${r.baseUrl}/data-saver/${r.chapter.hash}/$it" }
        else r.chapter.data.map { "${r.baseUrl}/data/${r.chapter.hash}/$it" }
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }
}

/** Obra bloqueada pela regra de conteúdo adulto. */
class BlockedContentException : Exception("Conteúdo adulto bloqueado.")
