package br.com.mangaq.data

import br.com.mangaq.data.api.MangaDexApi
import br.com.mangaq.data.model.Chapter
import br.com.mangaq.data.model.Genre
import br.com.mangaq.data.model.MangaFilter
import br.com.mangaq.data.model.PtBr
import br.com.mangaq.data.model.SortOrder
import br.com.mangaq.data.model.WEBTOON_TAGS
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
        val r = api.searchManga(
            originalLanguages = type.originalLanguages,
            excludedTags = excludedFor(type),
            offset = offset,
        )
        Page(r.data.map { it.toDomain() }.safe(), hasMore = r.offset + r.data.size < r.total)
    }

    /** HQs de super-herói (Marvel, DC etc.) com tradução PT-BR, quando existirem na fonte. */
    suspend fun superheroes(offset: Int = 0): Page<Manga> = io {
        val hero = tagIds(setOf("Superhero"))
        if (hero.isEmpty()) return@io Page(emptyList(), false)
        val r = api.searchManga(
            originalLanguages = ContentType.HQ.originalLanguages,
            includedTags = hero,
            excludedTags = excludedFor(ContentType.HQ),
            offset = offset,
        )
        Page(r.data.map { it.toDomain() }.safe(), hasMore = r.offset + r.data.size < r.total)
    }

    // --- Tags (cache) e regras de conteúdo -----------------------------------

    private var tagCache: Map<String, String>? = null // nome em inglês -> id

    private suspend fun tagIds(names: Set<String>): List<String> {
        val all = tagCache ?: runCatching {
            api.getTags().data.associate { (it.attributes.name["en"] ?: "") to it.id }
        }.getOrNull()?.also { tagCache = it } ?: return emptyList()
        return names.mapNotNull { all[it] }
    }

    /** Aba HQs: só quadrinhos tradicionais, sem webtoons/tiras longas. */
    private suspend fun excludedFor(type: ContentType?): List<String>? =
        if (type == ContentType.HQ) tagIds(WEBTOON_TAGS).ifEmpty { null } else null

    /** Bloqueio fixo de conteúdo adulto (mesmo que a fonte devolva por engano). */
    private fun List<Manga>.safe() = filterNot { it.isAdult }

    /** Busca paginada com filtros. Com texto e ordem padrão, ordena por relevância. */
    suspend fun search(filter: MangaFilter, offset: Int = 0): Page<Manga> = io {
        val order = if (filter.query.isNotBlank() && filter.sort == SortOrder.POPULAR) mapOf("order[relevance]" to "desc")
        else mapOf("order[${filter.sort.param}]" to filter.sort.dir)
        val r = api.searchManga(
            title = filter.query.ifBlank { null },
            originalLanguages = filter.type?.originalLanguages,
            includedTags = filter.genres.toList().ifEmpty { null },
            excludedTags = excludedFor(filter.type),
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

    /** Últimos lançamentos em PT-BR, um por obra, já com capa. */
    suspend fun recent(type: ContentType): List<RecentChapter> = io {
        val recent = api.getRecentChapters(originalLanguages = type.originalLanguages)
            .data.filter { it.isReadable() }
            .mapNotNull { it.toRecent() }
            .distinctBy { it.mangaId }
            .take(25)
        val mangas = byIds(recent.map { it.mangaId }).associateBy { it.id } // já sem conteúdo adulto
        recent
            .filter { r -> mangas[r.mangaId]?.let { m -> type != ContentType.HQ || !m.isWebtoon } ?: false }
            .map { it.copy(coverUrl = mangas[it.mangaId]?.coverUrl) }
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

/** Obra bloqueada pela regra de conteúdo adulto. */
class BlockedContentException : Exception("Conteúdo adulto bloqueado.")
