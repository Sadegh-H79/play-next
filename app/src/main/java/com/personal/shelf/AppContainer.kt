package com.personal.shelf

import android.content.Context
import androidx.room.Room
import com.personal.shelf.data.BackupRepository
import com.personal.shelf.data.DiskCache
import com.personal.shelf.data.LibraryRepository
import com.personal.shelf.data.MediaRepository
import com.personal.shelf.data.Recommender
import com.personal.shelf.data.ViewPrefs
import com.personal.shelf.data.local.MIGRATION_1_2
import com.personal.shelf.data.local.MIGRATION_2_3
import com.personal.shelf.data.local.MIGRATION_3_4
import com.personal.shelf.data.local.MIGRATION_4_5
import com.personal.shelf.data.local.ShelfDatabase
import com.personal.shelf.data.remote.IgdbApi
import com.personal.shelf.data.remote.IgdbClient
import com.personal.shelf.data.remote.OmdbApi
import com.personal.shelf.data.remote.TmdbApi
import com.personal.shelf.data.remote.TmdbAuthInterceptor
import com.personal.shelf.data.remote.TokenStore
import com.personal.shelf.data.remote.TwitchAuthApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.util.concurrent.TimeUnit

/** Simple manual dependency container, created once in [ShelfApp]. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    private val baseClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", "PlayNext/1.0 (personal Android media tracker)")
                    .build()
            )
        }
        .build()

    private fun retrofit(baseUrl: String, client: OkHttpClient = baseClient): Retrofit =
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

    private val tmdb: TmdbApi? = BuildConfig.TMDB_API_KEY.takeIf { it.isNotBlank() }?.let { key ->
        retrofit(
            "https://api.themoviedb.org/3/",
            baseClient.newBuilder().addInterceptor(TmdbAuthInterceptor(key)).build(),
        ).create(TmdbApi::class.java)
    }

    private val igdb: IgdbClient? =
        if (BuildConfig.IGDB_CLIENT_ID.isNotBlank() && BuildConfig.IGDB_CLIENT_SECRET.isNotBlank()) {
            IgdbClient(
                clientId = BuildConfig.IGDB_CLIENT_ID,
                clientSecret = BuildConfig.IGDB_CLIENT_SECRET,
                api = retrofit("https://api.igdb.com/v4/").create(IgdbApi::class.java),
                auth = retrofit("https://id.twitch.tv/").create(TwitchAuthApi::class.java),
                store = PrefsTokenStore(appContext),
            )
        } else null

    // Every schema change gets a real migration so the library on the phone is never wiped.
    private val database = Room.databaseBuilder(appContext, ShelfDatabase::class.java, "shelf.db")
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
        .build()

    val cache = DiskCache(File(appContext.cacheDir, "api"), json)

    /** Lives as long as the app; for work shared between screens. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val library = LibraryRepository(database.libraryDao(), appContext, appScope)
    private val omdb: OmdbApi? = BuildConfig.OMDB_API_KEY.takeIf { it.isNotBlank() }?.let {
        retrofit("https://www.omdbapi.com/").create(OmdbApi::class.java)
    }

    val media = MediaRepository(tmdb, igdb, cache, omdb, BuildConfig.OMDB_API_KEY)
    val backup = BackupRepository(database, library, appContext)
    val recommender = Recommender(library, media, cache)
    val viewPrefs = ViewPrefs(appContext)
}

/** Saves the Twitch token in the app's private settings file (only this app can read it). */
private class PrefsTokenStore(context: Context) : TokenStore {
    private val prefs = context.getSharedPreferences("igdb", Context.MODE_PRIVATE)

    override fun load(): Pair<String, Long>? {
        val token = prefs.getString("token", null) ?: return null
        return token to prefs.getLong("expiresAt", 0L)
    }

    override fun save(token: String, expiresAt: Long) {
        prefs.edit().putString("token", token).putLong("expiresAt", expiresAt).apply()
    }
}
