package com.personal.shelf.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** Open Library (books). No key needed. https://openlibrary.org/developers/api */
interface OpenLibraryApi {
    @GET("search.json")
    suspend fun search(
        @Query("q") query: String,
        @Query("fields") fields: String,
        @Query("limit") limit: Int,
    ): OlSearch

    @GET("works/{id}.json")
    suspend fun work(@Path("id") id: String): OlWork

    @GET("works/{id}/ratings.json")
    suspend fun ratings(@Path("id") id: String): OlRatings

    @GET("authors/{id}.json")
    suspend fun author(@Path("id") id: String): OlAuthor

    @GET("authors/{id}/works.json")
    suspend fun authorWorks(@Path("id") id: String, @Query("limit") limit: Int): OlAuthorWorks

    @GET("trending/{period}.json")
    suspend fun trending(@Path("period") period: String, @Query("limit") limit: Int): OlTrending

    companion object {
        const val SEARCH_FIELDS =
            "key,title,author_name,author_key,first_publish_year,cover_i,ratings_average,ratings_count"
    }
}

fun olCover(coverId: Long?, size: String = "L"): String? =
    coverId?.takeIf { it > 0 }?.let { "https://covers.openlibrary.org/b/id/$it-$size.jpg" }

fun olAuthorPhoto(photoId: Long?): String? =
    photoId?.takeIf { it > 0 }?.let { "https://covers.openlibrary.org/a/id/$it-M.jpg" }

/** Open Library text fields are either a plain string or {"type": ..., "value": ...}. */
fun JsonElement?.olText(): String? = when (this) {
    is JsonPrimitive -> if (isString) content else null
    is JsonObject -> this["value"]?.jsonPrimitive?.content
    else -> null
}?.trim()?.takeIf { it.isNotEmpty() }

@Serializable
data class OlDoc(
    val key: String = "",
    val title: String? = null,
    @SerialName("author_name") val authorName: List<String> = emptyList(),
    @SerialName("author_key") val authorKey: List<String> = emptyList(),
    @SerialName("first_publish_year") val firstPublishYear: Int? = null,
    @SerialName("cover_i") val coverId: Long? = null,
)

@Serializable
data class OlSearch(val docs: List<OlDoc> = emptyList())

@Serializable
data class OlTrending(val works: List<OlDoc> = emptyList())

@Serializable
data class OlKey(val key: String = "")

@Serializable
data class OlWorkAuthor(val author: OlKey? = null)

@Serializable
data class OlWork(
    val key: String = "",
    val title: String? = null,
    val description: JsonElement? = null,
    val covers: List<Long> = emptyList(),
    val authors: List<OlWorkAuthor> = emptyList(),
    val subjects: List<String> = emptyList(),
    @SerialName("first_publish_date") val firstPublishDate: String? = null,
)

@Serializable
data class OlRatingSummary(val average: Double? = null, val count: Int? = null)

@Serializable
data class OlRatings(val summary: OlRatingSummary? = null)

@Serializable
data class OlAuthor(
    val name: String? = null,
    val bio: JsonElement? = null,
    val photos: List<Long> = emptyList(),
)

@Serializable
data class OlAuthorWork(
    val key: String = "",
    val title: String? = null,
    val covers: List<Long> = emptyList(),
    @SerialName("first_publish_date") val firstPublishDate: String? = null,
)

@Serializable
data class OlAuthorWorks(val entries: List<OlAuthorWork> = emptyList())
