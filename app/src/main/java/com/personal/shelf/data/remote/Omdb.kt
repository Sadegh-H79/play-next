package com.personal.shelf.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * OMDb (omdbapi.com): IMDb's rating, Rotten Tomatoes' critic score and Metacritic's score for a title,
 * looked up by its IMDb id (which TMDB provides). Needs a free key, `OMDB_API_KEY` in local.properties.
 */
interface OmdbApi {
    @GET("./")
    suspend fun title(@Query("i") imdbId: String, @Query("apikey") key: String): OmdbTitle
}

@Serializable
data class OmdbTitle(
    @SerialName("Response") val response: String? = null,
    @SerialName("imdbRating") val imdbRating: String? = null,
    @SerialName("imdbVotes") val imdbVotes: String? = null,
    @SerialName("Metascore") val metascore: String? = null,
    @SerialName("Ratings") val ratings: List<OmdbRating> = emptyList(),
)

@Serializable
data class OmdbRating(
    @SerialName("Source") val source: String = "",
    @SerialName("Value") val value: String = "",
)
