package br.com.mangaq.data.api

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.QueryMap

/** Idioma fixo do app: tudo que é capítulo/tradução passa por aqui. */
const val LANG_PT_BR = "pt-br"

/**
 * Português sem região. Muitas scans brasileiras marcam o capítulo só como "pt";
 * esses capítulos entram apenas quando não existe a versão pt-br do mesmo número.
 */
const val LANG_PT = "pt"

/**
 * Classificações permitidas. "erotica" e "pornographic" NUNCA são pedidas à API
 * e, se aparecerem mesmo assim, são barradas em MangaRepository (bloqueio fixo, sem ajuste).
 */
val SAFE_RATINGS = listOf("safe", "suggestive")
val BLOCKED_RATINGS = setOf("erotica", "pornographic")

interface MangaDexApi {

    /** Busca/lista de obras que POSSUEM ao menos um capítulo em PT-BR. */
    @GET("manga")
    suspend fun searchManga(
        @Query("title") title: String? = null,
        @Query("ids[]") ids: List<String>? = null,
        @Query("availableTranslatedLanguage[]") available: List<String> = listOf(LANG_PT_BR),
        @Query("originalLanguage[]") originalLanguages: List<String>? = null,
        @Query("includedTags[]") includedTags: List<String>? = null,
        @Query("status[]") status: List<String>? = null,
        @Query("contentRating[]") ratings: List<String> = SAFE_RATINGS,
        @Query("includes[]") includes: List<String> = listOf("cover_art"),
        @QueryMap order: Map<String, String> = mapOf("order[followedCount]" to "desc"),
        @Query("limit") limit: Int = 30,
        @Query("offset") offset: Int = 0,
    ): ListResponse<MangaDto>

    @GET("manga/{id}")
    suspend fun getManga(
        @Path("id") id: String,
        @Query("includes[]") includes: List<String> = listOf("cover_art", "author"),
    ): EntityResponse<MangaDto>

    /** Capítulos da obra, SEMPRE filtrados para PT-BR. */
    @GET("manga/{id}/feed")
    suspend fun getMangaFeed(
        @Path("id") id: String,
        @Query("translatedLanguage[]") languages: List<String> = listOf(LANG_PT_BR),
        @Query("includes[]") includes: List<String> = listOf("scanlation_group"),
        @Query("contentRating[]") ratings: List<String> = SAFE_RATINGS,
        @QueryMap order: Map<String, String> = mapOf("order[chapter]" to "desc"),
        @Query("limit") limit: Int = 100,
        @Query("offset") offset: Int = 0,
    ): ListResponse<ChapterDto>

    /** Últimos capítulos publicados em PT-BR (tela inicial). */
    @GET("chapter")
    suspend fun getRecentChapters(
        @Query("translatedLanguage[]") languages: List<String> = listOf(LANG_PT_BR),
        @Query("originalLanguage[]") originalLanguages: List<String>? = null,
        @Query("includes[]") includes: List<String> = listOf("manga", "scanlation_group"),
        @Query("contentRating[]") ratings: List<String> = SAFE_RATINGS,
        @QueryMap order: Map<String, String> = mapOf("order[readableAt]" to "desc"),
        @Query("limit") limit: Int = 40,
    ): ListResponse<ChapterDto>

    @GET("chapter/{id}")
    suspend fun getChapter(
        @Path("id") id: String,
        @Query("includes[]") includes: List<String> = listOf("manga", "scanlation_group"),
    ): EntityResponse<ChapterDto>

    /** Lista de gêneros/temas (para o filtro de Explorar). */
    @GET("manga/tag")
    suspend fun getTags(): ListResponse<TagDto>

    /** Servidor de imagens de um capítulo. */
    @GET("at-home/server/{chapterId}")
    suspend fun getAtHome(@Path("chapterId") chapterId: String): AtHomeResponse

    /** Capas de todos os volumes da obra. */
    @GET("cover")
    suspend fun getCovers(
        @Query("manga[]") mangaId: String,
        @QueryMap order: Map<String, String> = mapOf("order[volume]" to "asc"),
        @Query("limit") limit: Int = 100,
    ): ListResponse<CoverDto>

    companion object {
        const val BASE_URL = "https://api.mangadex.org/"

        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            explicitNulls = false
        }

        fun create(client: OkHttpClient): MangaDexApi = Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(MangaDexApi::class.java)
    }
}
