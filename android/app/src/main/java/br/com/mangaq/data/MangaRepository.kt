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

    suspend fun popular(type: ContentType, offset: Int = 0): Page<Manga> = io {
        val r = api.searchManga(originalLanguages = type.originalLanguages, offset = offset)
        Page(r.data.map { it.toDomain() }, hasMore = r.offset + r.data.size < r.total)
    }

    /** Busca paginada com filtros. Com texto e ordem padrão, ordena por relevância. */
    suspend fun search(filter: MangaFilter, offset: Int = 0): Page<Manga> = io {
        val order = if (filter.query.isNotBlank() && filter.sort == SortOrder.POPULAR) mapOf("order[relevance]" to "desc")
        else mapOf("order[${filter.sort.param}]" to filter.sort.dir)
        val r = api.searchManga(
            title = filter.query.ifBlank { null },
            originalLanguages = filter.type?.originalLanguages,
            includedTags = filter.genres.toList().ifEmpty { null },
            status = filter.status.map { it.param }.ifEmpty { null },
            order = order,
            offset = offset,
        )
        Page(r.data.map { it.toDomain() }, hasMore = r.offset + r.data.size < r.total)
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
            api.searchManga(ids = chunk, limit = chunk.size).data.map { it.toDomain() }
        }
    }

    suspend fun manga(id: String): Manga = io { api.getManga(id).data.toDomain() }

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

    /** Últimos lançamentos em PT-BR, um por obra, já com capa. */
    suspend fun recent(type: ContentType): List<RecentChapter> = io {
        val recent = api.getRecentChapters(originalLanguages = type.originalLanguages)
            .data.filter { it.isReadable() }
            .mapNotNull { it.toRecent() }
            .distinctBy { it.mangaId }
            .take(15)
        val covers = byIds(recent.map { it.mangaId }).associate { it.id to it.coverUrl }
        recent.map { it.copy(coverUrl = covers[it.mangaId]) }
    }

    suspend fun chapter(id: String): Chapter = io { api.getChapter(id).data.toDomain() }

    /** URLs das páginas. dataSaver = imagens comprimidas (economia de dados). */
    suspend fun pageUrls(chapterId: String, dataSaver: Boolean): List<String> = io {
        val r = api.getAtHome(chapterId)
        if (dataSaver) r.chapter.dataSaver.map { "${r.baseUrl}/data-saver/${r.chapter.hash}/$it" }
        else r.chapter.data.map { "${r.baseUrl}/data/${r.chapter.hash}/$it" }
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }
}
