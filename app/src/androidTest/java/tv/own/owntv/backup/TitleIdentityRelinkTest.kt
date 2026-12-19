package tv.own.owntv.backup

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import tv.own.owntv.core.backup.TitleIdentity
import tv.own.owntv.core.backup.UserDataResolver
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.*
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.SourceType

/**
 * ROADMAP C11 on the real Room schema: a favorite survives the provider renaming a film AND giving it a new
 * id, because the record remembers the work (confident TMDB id). Core's own instrumentation tests do not run
 * in this repository's CI, so the promise is pinned here too. Synthetic data only.
 */
@RunWith(AndroidJUnit4::class)
class TitleIdentityRelinkTest {
    @Test fun favoriteFollowsTheSameWorkWhenTheProviderChangesIdAndName() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, OwnTVDatabase::class.java).setDriver(BundledSQLiteDriver())
            .allowMainThreadQueries().build()
        try {
            val resolver = UserDataResolver(context, db.channelDao(), db.movieDao(), db.seriesDao(), db.profileDao(),
                db.favoriteDao(), db.historyDao(), db.progressDao(), db.contentOrderDao(), db.customCategoryDao(),
                db.seriesSortOrderDao(), db.tombstoneDao(), db, db.metadataDao())
            val profile = db.profileDao().insert(ProfileEntity(name = "Synthetic", avatarColor = 0))
            val source = db.sourceDao().insert(SourceEntity(name = "Synthetic", type = SourceType.XTREAM, url = "https://example.invalid", username = "u"))
            suspend fun movie(remote: String, name: String): Long {
                db.movieDao().insertAll(listOf(MovieEntity(sourceId = source, name = name, streamUrl = "https://example.invalid/$remote", remoteId = remote)))
                return db.movieDao().findByRemote(source, remote)!!.id
            }
            val old = movie("m-old", "SE| Synthetic Film (2017)")
            db.metadataDao().upsertMatch(MetadataMatchEntity("movie:$source:m-old", "movie", 900001, 0.97, 1))
            db.favoriteDao().add(FavoriteEntity(profileId = profile, mediaType = MediaType.MOVIE, itemId = old, addedAt = 7))

            val snapshot = resolver.exportForSource(source, setOf("fav"))
            assertEquals(900001, snapshot.getJSONObject(0).getInt(TitleIdentity.KEY))
            db.movieDao().clearSource(source)
            val renamed = movie("m-new", "Synthetic Film 4K")
            db.metadataDao().upsertMatch(MetadataMatchEntity("movie:$source:m-new", "movie", 900001, 0.95, 2))
            movie("m-weak", "Synthetic")
            db.metadataDao().upsertMatch(MetadataMatchEntity("movie:$source:m-weak", "movie", 900001, 0.5, 3))

            resolver.relinkAfterSync(snapshot)

            val favorite = db.favoriteDao().getAllOnce().single()
            assertEquals(renamed, favorite.itemId)
            assertEquals(7L, favorite.addedAt)
        } finally { db.close() }
    }
}
