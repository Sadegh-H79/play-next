package com.personal.shelf.data.remote

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

/** IGDB (games), authenticated with a Twitch app. https://api-docs.igdb.com */
interface IgdbApi {
    @POST("games")
    suspend fun games(
        @Header("Client-ID") clientId: String,
        @Header("Authorization") auth: String,
        @Body body: RequestBody,
    ): List<IgdbGame>

    @POST("companies")
    suspend fun companies(
        @Header("Client-ID") clientId: String,
        @Header("Authorization") auth: String,
        @Body body: RequestBody,
    ): List<IgdbCompany>

    @POST("artworks")
    suspend fun artworks(
        @Header("Client-ID") clientId: String,
        @Header("Authorization") auth: String,
        @Body body: RequestBody,
    ): List<IgdbArtwork>

    @POST("game_time_to_beats")
    suspend fun timeToBeat(
        @Header("Client-ID") clientId: String,
        @Header("Authorization") auth: String,
        @Body body: RequestBody,
    ): List<IgdbTimeToBeat>
}

interface TwitchAuthApi {
    @POST("oauth2/token")
    suspend fun token(
        @Query("client_id") clientId: String,
        @Query("client_secret") clientSecret: String,
        @Query("grant_type") grantType: String,
    ): TwitchToken
}

@Serializable
data class TwitchToken(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresIn: Long = 3600,
)

@Serializable
data class IgdbImage(@SerialName("image_id") val imageId: String? = null)

/** An artwork with its kind (key art, logo...). IGDB moved the kind from artwork_type to image_type. */
@Serializable
data class IgdbArtwork(
    @SerialName("image_id") val imageId: String? = null,
    @SerialName("image_type") val imageType: IgdbKind? = null,
    @SerialName("artwork_type") val artworkType: IgdbKind? = null,
) {
    val kind: String get() = (imageType ?: artworkType)?.let { "${it.name.orEmpty()} ${it.slug.orEmpty()}".lowercase() }.orEmpty()
    val isLogo: Boolean get() = "logo" in kind
}

@Serializable
data class IgdbKind(val name: String? = null, val slug: String? = null)

@Serializable
data class IgdbNamed(
    val id: Long = 0,
    val name: String? = null,
    val abbreviation: String? = null,
)

@Serializable
data class IgdbCompany(
    val id: Long = 0,
    val name: String? = null,
    val description: String? = null,
    val logo: IgdbImage? = null,
)

@Serializable
data class IgdbInvolvedCompany(
    val company: IgdbCompany? = null,
    val developer: Boolean = false,
    val publisher: Boolean = false,
)

@Serializable
data class IgdbVideo(@SerialName("video_id") val videoId: String? = null)

@Serializable
data class IgdbGame(
    val id: Long = 0,
    val name: String? = null,
    val summary: String? = null,
    val storyline: String? = null,
    val url: String? = null,
    val cover: IgdbImage? = null,
    val artworks: List<IgdbImage> = emptyList(),
    val screenshots: List<IgdbImage> = emptyList(),
    @SerialName("first_release_date") val firstReleaseDate: Long? = null,
    val platforms: List<IgdbNamed> = emptyList(),
    val genres: List<IgdbNamed> = emptyList(),
    @SerialName("total_rating") val totalRating: Double? = null,
    @SerialName("total_rating_count") val totalRatingCount: Int? = null,
    @SerialName("involved_companies") val involvedCompanies: List<IgdbInvolvedCompany> = emptyList(),
    val videos: List<IgdbVideo> = emptyList(),
    @SerialName("similar_games") val similarGames: List<IgdbGame> = emptyList(),
)

/** Seconds to finish: rushed, main story, completionist. */
@Serializable
data class IgdbTimeToBeat(
    val hastily: Long? = null,
    val normally: Long? = null,
    val completely: Long? = null,
)

fun igdbImage(imageId: String?, size: String = "t_cover_big", extension: String = "jpg"): String? =
    imageId?.takeIf { it.isNotBlank() }?.let { "https://images.igdb.com/igdb/image/upload/$size/$it.$extension" }

/** Company logos are often transparent, so they're fetched as PNG. */
fun igdbLogo(imageId: String?): String? = igdbImage(imageId, "t_logo_med", "png")

/** Keeps the Twitch access token between app launches (it's valid for about two months). */
interface TokenStore {
    fun load(): Pair<String, Long>?
    fun save(token: String, expiresAt: Long)
}

/** Wraps IGDB calls with an app access token that is fetched and refreshed automatically. */
class IgdbClient(
    private val clientId: String,
    private val clientSecret: String,
    private val api: IgdbApi,
    private val auth: TwitchAuthApi,
    private val store: TokenStore? = null,
) {
    private val mutex = Mutex()
    private var token: String? = null
    private var expiresAt = 0L

    // Reusing the saved token skips a round trip to Twitch before the first IGDB call of each launch.
    private suspend fun bearer(forceRefresh: Boolean = false): String = mutex.withLock {
        val now = System.currentTimeMillis()
        if (token == null && !forceRefresh) {
            store?.load()?.let { (t, exp) -> token = t; expiresAt = exp }
        }
        if (forceRefresh || token == null || now >= expiresAt) {
            val fresh = auth.token(clientId, clientSecret, "client_credentials")
            token = fresh.accessToken
            expiresAt = now + (fresh.expiresIn - 300).coerceAtLeast(60) * 1000
            store?.save(fresh.accessToken, expiresAt)
        }
        "Bearer $token"
    }

    private suspend fun <T> authorized(block: suspend (String) -> T): T = try {
        block(bearer())
    } catch (e: HttpException) {
        if (e.code() == 401) block(bearer(forceRefresh = true)) else throw e
    }

    private fun body(query: String) = query.toRequestBody("text/plain".toMediaType())

    suspend fun games(query: String): List<IgdbGame> =
        authorized { api.games(clientId, it, body(query)) }

    suspend fun companies(query: String): List<IgdbCompany> =
        authorized { api.companies(clientId, it, body(query)) }

    suspend fun timeToBeat(gameId: String): IgdbTimeToBeat? =
        authorized { api.timeToBeat(clientId, it, body("fields hastily,normally,completely; where game_id = $gameId;")) }
            .firstOrNull()

    /**
     * The game's artworks with their kind (key art, logo...), so the page can use the logo as its title
     * and keep it out of the banner. Tries the current `image_type` field and then the older
     * `artwork_type`; null if neither works (the page then works as before, without a logo).
     */
    suspend fun typedArtworks(gameId: String): List<IgdbArtwork>? {
        for (field in listOf("image_type", "artwork_type")) {
            val arts = runCatching {
                authorized {
                    api.artworks(clientId, it, body("fields image_id,$field.name,$field.slug; where game = $gameId; limit 50;"))
                }
            }.getOrNull()?.filter { !it.imageId.isNullOrBlank() } ?: continue
            if (arts.any { it.kind.isNotBlank() }) return arts
        }
        return null
    }

    companion object {
        const val SUMMARY_FIELDS = "fields name,cover.image_id,first_release_date;"
        const val DETAIL_FIELDS =
            "fields name,summary,storyline,url,cover.image_id,artworks.image_id,screenshots.image_id," +
                "first_release_date,platforms.name,platforms.abbreviation,genres.name,total_rating," +
                "total_rating_count,involved_companies.company.name,involved_companies.company.logo.image_id," +
                "involved_companies.developer," +
                "involved_companies.publisher,videos.video_id;"
        const val SIMILAR_FIELDS =
            "fields similar_games.name,similar_games.cover.image_id,similar_games.first_release_date;"
    }
}
