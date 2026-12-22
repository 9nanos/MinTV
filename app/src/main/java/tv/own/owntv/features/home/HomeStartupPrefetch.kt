package tv.own.owntv.features.home

import kotlinx.coroutines.flow.first
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.profiles.StartupSeed

/** Home's small first-read inputs, as its own flows would emit them for [profile]. */
internal data class HomeStartupInputs(
    val profile: Long,
    val access: SmartSourceAccess,
    val movies: SectionCustomizations,
    val series: SectionCustomizations,
    val profileEntity: ProfileEntity,
    val row: tv.own.owntv.features.live.SwedishRowContext,
)

/**
 * Roadmap A2h: Home's first snapshot waits for four small Room/DataStore reads, and its collectors only
 * start after the first frame, which on a cold start is the slow one. Read on IO at process start (next
 * to the profile prefetch), they seed those collectors, so Home's read starts as soon as it is active
 * instead of a few recompositions later. Only a seed: the real flows still replace it at once.
 */
internal object HomeStartupPrefetch {
    val inputs = StartupSeed<HomeStartupInputs>()

    suspend fun read(settings: SettingsRepository, db: OwnTVDatabase, custom: CustomizationStore) {
        val sources = activeProfileSources(settings, db.sourceDao()).first()
        val profile = sources.profileId
        if (profile < 0) return
        val entity = db.profileDao().observeById(profile).first() ?: return
        inputs.offer(HomeStartupInputs(
            profile,
            SmartSourceAccess(sources.profileId, sources.liveSourceIds, sources.movieSourceIds, sources.seriesSourceIds),
            custom.observe(profile, MediaType.MOVIE).first(),
            custom.observe(profile, MediaType.SERIES).first(),
            entity,
            tv.own.owntv.features.live.SwedishRowContext(profile, sources.liveSourceIds,
                custom.observe(profile, MediaType.LIVE).first(), settings.epgOffsetMinutes.first()),
        ))
    }
}
