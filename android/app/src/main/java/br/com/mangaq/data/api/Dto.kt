package br.com.mangaq.data.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/* DTOs da MangaDex API v5 (apenas os campos usados pelo app). */

@Serializable
data class ListResponse<T>(
    val result: String = "",
    val data: List<T> = emptyList(),
    val limit: Int = 0,
    val offset: Int = 0,
    val total: Int = 0,
)

@Serializable
data class EntityResponse<T>(
    val result: String = "",
    val data: T,
)

@Serializable
data class RelationshipDto(
    val id: String,
    val type: String,
    /** Só vem preenchido quando a relação é pedida via includes[]. */
    val attributes: JsonObject? = null,
)

@Serializable
data class MangaDto(
    val id: String,
    val attributes: MangaAttributes,
    val relationships: List<RelationshipDto> = emptyList(),
)

@Serializable
data class MangaAttributes(
    val title: Map<String, String> = emptyMap(),
    val altTitles: List<Map<String, String>> = emptyList(),
    /** Objeto {idioma: texto}; a API devolve [] quando vazio, por isso JsonElement. */
    val description: JsonElement? = null,
    val originalLanguage: String = "ja",
    val status: String? = null,
    val year: Int? = null,
    val contentRating: String? = null,
    val publicationDemographic: String? = null,
    val lastChapter: String? = null,
    val tags: List<TagDto> = emptyList(),
    val availableTranslatedLanguages: List<String?> = emptyList(),
)

@Serializable
data class TagDto(
    val id: String,
    val attributes: TagAttributes,
)

@Serializable
data class TagAttributes(
    val name: Map<String, String> = emptyMap(),
    val group: String = "",
)

@Serializable
data class ChapterDto(
    val id: String,
    val attributes: ChapterAttributes,
    val relationships: List<RelationshipDto> = emptyList(),
)

@Serializable
data class ChapterAttributes(
    val volume: String? = null,
    val chapter: String? = null,
    val title: String? = null,
    val translatedLanguage: String = "",
    val externalUrl: String? = null,
    val pages: Int = 0,
    val readableAt: String? = null,
    val publishAt: String? = null,
)

/** Capa (cover_art): uma por volume e idioma. */
@Serializable
data class CoverDto(
    val id: String,
    val attributes: CoverAttributes,
)

@Serializable
data class CoverAttributes(
    val volume: String? = null,
    val fileName: String,
    val locale: String? = null,
)

@Serializable
data class AtHomeResponse(
    val result: String = "",
    val baseUrl: String,
    val chapter: AtHomeChapter,
)

@Serializable
data class AtHomeChapter(
    val hash: String,
    val data: List<String> = emptyList(),
    val dataSaver: List<String> = emptyList(),
)
