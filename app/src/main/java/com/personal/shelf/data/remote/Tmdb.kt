package com.personal.shelf.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.Interceptor
import okhttp3.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** The Movie Database (movies + series). https://developer.themoviedb.org */
interface TmdbApi {
    @GET("search/multi")
    suspend fun search(
        @Query("query") query: String,
        @Query("include_adult") includeAdult: Boolean,
    ): TmdbPage<TmdbItem>

    @GET("search/movie")
    suspend fun searchMovies(
        @Query("query") query: String,
        @Query("include_adult") includeAdult: Boolean,
    ): TmdbPage<TmdbItem>

    @GET("search/tv")
    suspend fun searchSeries(
        @Query("query") query: String,
        @Query("include_adult") includeAdult: Boolean,
    ): TmdbPage<TmdbItem>

    @GET("movie/{id}")
    suspend fun movie(@Path("id") id: String, @Query("append_to_response") append: String?): TmdbDetail

    @GET("tv/{id}")
    suspend fun tv(@Path("id") id: String, @Query("append_to_response") append: String?): TmdbDetail

    /** Only the logos are used: the title treatments (wordmarks) shown in place of the plain title. */
    @GET("movie/{id}/images")
    suspend fun movieImages(@Path("id") id: String, @Query("include_image_language") languages: String): TmdbImages

    @GET("tv/{id}/images")
    suspend fun tvImages(@Path("id") id: String, @Query("include_image_language") languages: String): TmdbImages

    @GET("person/{id}")
    suspend fun person(@Path("id") id: String, @Query("append_to_response") append: String): TmdbPerson

    @GET("trending/all/week")
    suspend fun trending(): TmdbPage<TmdbItem>

    @GET("movie/popular")
    suspend fun popularMovies(@Query("region") region: String?): TmdbPage<TmdbItem>

    @GET("movie/upcoming")
    suspend fun upcomingMovies(@Query("region") region: String?): TmdbPage<TmdbItem>

    @GET("tv/popular")
    suspend fun popularSeries(): TmdbPage<TmdbItem>

    @GET("tv/on_the_air")
    suspend fun airingSeries(): TmdbPage<TmdbItem>

    @GET("movie/top_rated")
    suspend fun topRatedMovies(@Query("region") region: String?): TmdbPage<TmdbItem>

    @GET("tv/top_rated")
    suspend fun topRatedSeries(): TmdbPage<TmdbItem>

    @GET("movie/{id}/recommendations")
    suspend fun movieRecommendations(@Path("id") id: String): TmdbPage<TmdbItem>

    @GET("tv/{id}/recommendations")
    suspend fun tvRecommendations(@Path("id") id: String): TmdbPage<TmdbItem>
}

/** Accepts either the v3 API key or the v4 read-access token. */
class TmdbAuthInterceptor(private val key: String) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val authed = if (key.startsWith("eyJ")) {
            request.newBuilder().header("Authorization", "Bearer $key").build()
        } else {
            request.newBuilder().url(request.url.newBuilder().addQueryParameter("api_key", key).build()).build()
        }
        return chain.proceed(authed)
    }
}

fun tmdbImage(path: String?, size: String = "w342"): String? =
    path?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/$size$it" }

@Serializable
data class TmdbPage<T>(val results: List<T> = emptyList())

@Serializable
data class TmdbItem(
    val id: Long = 0,
    @SerialName("media_type") val mediaType: String? = null,
    val title: String? = null,
    val name: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    val character: String? = null,
    val job: String? = null,
    val popularity: Double? = null,
)

@Serializable
data class TmdbNamed(val id: Long = 0, val name: String = "")

@Serializable
data class TmdbVideo(
    val key: String = "",
    val site: String = "",
    val type: String = "",
    val official: Boolean = false,
)

@Serializable
data class TmdbVideos(val results: List<TmdbVideo> = emptyList())

@Serializable
data class TmdbCredits(
    val cast: List<TmdbItem> = emptyList(),
    val crew: List<TmdbItem> = emptyList(),
)

@Serializable
data class TmdbEpisode(
    @SerialName("air_date") val airDate: String? = null,
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("episode_number") val episodeNumber: Int = 0,
    val name: String? = null,
)

@Serializable
data class TmdbSeason(
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("episode_count") val episodeCount: Int = 0,
    val name: String? = null,
)

@Serializable
data class TmdbDetail(
    val id: Long = 0,
    val title: String? = null,
    val name: String? = null,
    val overview: String? = null,
    val tagline: String? = null,
    val status: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("vote_count") val voteCount: Int? = null,
    val runtime: Int? = null,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    @SerialName("number_of_seasons") val numberOfSeasons: Int? = null,
    @SerialName("number_of_episodes") val numberOfEpisodes: Int? = null,
    val genres: List<TmdbNamed> = emptyList(),
    val networks: List<TmdbNamed> = emptyList(),
    @SerialName("created_by") val createdBy: List<TmdbItem> = emptyList(),
    @SerialName("next_episode_to_air") val nextEpisodeToAir: TmdbEpisode? = null,
    val seasons: List<TmdbSeason> = emptyList(),
    val videos: TmdbVideos? = null,
    val credits: TmdbCredits? = null,
    val recommendations: TmdbPage<TmdbItem>? = null,
    /** Movies carry their IMDb id directly; series only through external_ids. */
    @SerialName("imdb_id") val imdbId: String? = null,
    @SerialName("external_ids") val externalIds: TmdbExternalIds? = null,
)

@Serializable
data class TmdbImages(val logos: List<TmdbLogo> = emptyList())

@Serializable
data class TmdbLogo(
    @SerialName("file_path") val filePath: String? = null,
    @SerialName("iso_639_1") val language: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
)

/**
 * The best title logo: one in the device language, else English, else a language-free one; best voted first.
 * SVG logos are skipped because the image loader only decodes bitmaps.
 */
fun TmdbImages.bestLogoUrl(deviceLanguage: String): String? {
    val usable = logos.filter { !it.filePath.isNullOrBlank() && !it.filePath.endsWith(".svg", ignoreCase = true) }
    val pick = listOf(deviceLanguage, "en", null).firstNotNullOfOrNull { lang ->
        usable.filter { it.language == lang }.maxByOrNull { it.voteAverage }
    } ?: return null
    return tmdbImage(pick.filePath, "w500")
}

@Serializable
data class TmdbExternalIds(@SerialName("imdb_id") val imdbId: String? = null)

@Serializable
data class TmdbPerson(
    val id: Long = 0,
    val name: String = "",
    val biography: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    @SerialName("known_for_department") val knownForDepartment: String? = null,
    @SerialName("combined_credits") val combinedCredits: TmdbCredits? = null,
)
