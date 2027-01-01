package tv.own.owntv.features.live

import android.content.Context
import androidx.room.useWriterConnection
import tv.own.owntv.features.catalog.catalogVersionWithinBudget
import tv.own.owntv.features.catalog.NativeReadKind
import tv.own.owntv.features.catalog.NativeReadWork
import tv.own.owntv.features.catalog.readCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.model.MediaType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.content.SharedPreferences

internal data class SwedishChoices(val showUhd: Boolean = false, val showVariants: Boolean = false,
    val order: List<String> = emptyList(), val hidden: Set<String> = emptySet(), val preferred: Map<String, String> = emptyMap())
internal data class SwedishLibrary(val groups: List<SwedishGroup>, val bounded: Boolean = false)

/** Stored channel choices for one profile; empty, oversized, broken or another owner's data gives defaults. */
internal fun decodeSwedishChoices(raw: String?, owner: Long): SwedishChoices = runCatching {
    if (raw == null) return@runCatching SwedishChoices()
    require(raw.length <= 65_536)
    val o = JSONObject(raw); require(o.getLong("owner") == owner)
    // A broken entry (null, or not text) is skipped on its own; it must not reset the whole
    // profile's order, hidden channels and preferred sources (B26).
    fun text(value: Any?) = (value as? String)?.takeIf { it.isNotBlank() }
    fun list(key: String) = o.optJSONArray(key)?.let { a -> (0 until minOf(a.length(), 4096)).mapNotNull { text(a.opt(it)) } }.orEmpty()
    val preferred = o.optJSONObject("preferred")
    SwedishChoices(o.optBoolean("uhd"), o.optBoolean("variants"), list("order"), list("hidden").toSet(),
        preferred?.keys()?.asSequence()?.take(4096)?.mapNotNull { key -> text(preferred.opt(key))?.let { key to it } }?.toMap().orEmpty())
}.getOrDefault(SwedishChoices())

internal fun encodeSwedishChoices(owner: Long, value: SwedishChoices): String =
    JSONObject().put("owner", owner).put("uhd", value.showUhd).put("variants", value.showVariants)
        .put("order", JSONArray(value.order)).put("hidden", JSONArray(value.hidden.toList()))
        .put("preferred", JSONObject(value.preferred)).toString()

// Shared matcher: catalog rebuilds may scan thousands of provider rows. Avoid
// compiling this regex for every recognized channel during each TV entry.
private val broadcastVariantEpg = Regex("(?:stockholm|skane|skåne|goteborg|göteborg|\\+1|english|norsk|dansk)")

/** Derived compact index from existing Room tables. No stream URLs, DB migration or catalog mutation. */
internal class SwedishChannelStore(context: Context, private val db: OwnTVDatabase, private val customize: CustomizationStore) {
    private val prefs = context.getSharedPreferences("mintv-swedish-channels", 0)
    private val writes = Mutex()
    private val catalogReads = Mutex()
    // One bounded projection, no stream URLs or credentials. Permission metadata is read anew
    // for EVERY request; neither a cached library nor an old profile grants playback access.
    private data class Access(val profile: Long, val owner: Long, val kids: Boolean,
        val sources: List<Long>, val forbidden: Set<Long>, val hidden: Set<String>)
    private data class CatalogStamp(val localChanges: Long, val externalVersion: Long)
    private data class Projection(val access: Access, val revision: CatalogStamp,
        val variants: List<SwedishVariant>, val bounded: Boolean)
    private var projection: Projection? = null
    private val diskCache = SwedishLibraryDiskCache(java.io.File(context.noBackupFilesDir, "mintv-swedish-library.json"))
    private val firstLibraryRead = java.util.concurrent.atomic.AtomicBoolean(false)
    /** Room has one writer connection for this non-autoclosing database. Read both SQLite
     * counters there: total_changes covers its writes, data_version covers other connections.
     * A pooled READER's data_version alone is not comparable across different connections.
     * The writer slot is released immediately after this constant-size read, never held during
     * catalogue scanning or computation. No data, schema or invalidation state is modified.
     */
    private suspend fun catalogStamp(): CatalogStamp? = catalogVersionWithinBudget { db.useWriterConnection { connection ->
        NativeReadWork.record(NativeReadKind.CATALOG_VERSION)
        connection.usePrepared("SELECT total_changes(), data_version FROM pragma_data_version") { statement ->
            check(statement.step())
            CatalogStamp(statement.getLong(0), statement.getLong(1))
        }
    } }
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun observeChoices(profile: Long) = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == "profile:$profile") trySend(Unit)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate().combine(db.profileDao().observeById(profile)) { _, _ -> Unit }.mapLatest { choices(profile) }
    suspend fun owner(profile: Long): Long? = withContext(Dispatchers.IO) { db.profileDao().getById(profile)?.createdAt }
    suspend fun choices(profile: Long): SwedishChoices = withContext(Dispatchers.IO) {
        val owner = db.profileDao().getById(profile)?.createdAt ?: return@withContext SwedishChoices()
        decodeSwedishChoices(prefs.getString("profile:$profile", null), owner)
    }
    suspend fun save(profile: Long, value: SwedishChoices) = writes.withLock { persist(profile, value) }
    /** Merge only this choice into the latest preferences; never overwrite order/hidden/UHD settings. */
    suspend fun savePreferred(profile: Long, expectedOwner: Long, identity: String, key: String,
        available: suspend () -> Boolean) = writes.withLock {
        check(owner(profile) == expectedOwner && available())
        val latest = choices(profile)
        check(owner(profile) == expectedOwner)
        persist(profile, latest.copy(preferred = latest.preferred + (identity to key)), expectedOwner)
    }
    private suspend fun persist(profile: Long, value: SwedishChoices, expectedOwner: Long? = null) = withContext(Dispatchers.IO) {
        val owner = db.profileDao().getById(profile)?.createdAt
        if (owner == null) {
            check(expectedOwner == null) // Preserve legacy collection-save no-op while profiles load.
            return@withContext
        }
        check(expectedOwner == null || owner == expectedOwner)
        val raw = encodeSwedishChoices(owner, value)
        require(raw.length <= 65_536)
        val key = "profile:$profile"
        val previous = prefs.getString(key, null)
        // Android can publish the in-memory value before reporting a failed disk commit.
        // Restore the previous value on failure; never proceed to playback or claim success.
        val saved = runCatching { prefs.edit().putString(key, raw).commit() }.getOrDefault(false)
        if (!saved) runCatching { prefs.edit().putString(key, previous).commit() }
        check(saved)
    }
    private class CatalogRow(val id: Long, val sourceId: Long, val remoteId: String?, val name: String,
        val number: Int?, val categoryId: Long?, val epg: String?)

    /** One row's recognition, as cached on disk: the broadcaster name, or whether a PPV check is needed. */
    private class RowRecognition(val id: Long, val broadcaster: SwedishName?, val ppvPossible: Boolean)

    private fun variantOf(row: CatalogRow, hiddenItems: Map<String, *>, forbidden: Set<Long>,
        categoryNames: Map<Long, String>, now: Long, cached: SwedishLibraryDiskCache.Entry?): Pair<SwedishVariant?, RowRecognition?> {
        val raw = row.name
        val stable = "${row.sourceId}:${row.remoteId ?: raw}"
        if (stable in hiddenItems || row.categoryId != null && row.categoryId in forbidden) return null to null
        val broadcaster = if (cached != null) cached.names[row.id] else SwedishChannels.recognize(raw)
        // Whether the name parses as a PPV event does not depend on the time, so it can be cached;
        // whether the event is still on does, so SportPpvSlots always runs live.
        val ppvPossible = broadcaster == null &&
            (if (cached != null) row.id in cached.ppv else tv.own.owntv.features.sports.PpvEvents.parseAny(raw, 0L) != null)
        val recognition = RowRecognition(row.id, broadcaster, ppvPossible)
        // A booked pay-per-view slot joins Hockey & sport by the match in its name (F4).
        val recognized = broadcaster ?: (if (ppvPossible) SportPpvSlots.recognize(raw,
            row.categoryId?.let { categoryNames[it] }, stable, now) else null) ?: return null to recognition
        val epg = if (broadcaster == null) null else row.epg
        // Only explicit regional/time-shift/audio EPG evidence refines a broadcaster.
        // Different arbitrary provider EPG namespaces do not prove distinct services.
        val distinct = epg?.lowercase(java.util.Locale.ROOT)?.takeIf {
            broadcastVariantEpg.containsMatchIn(it)
        }
        val name = recognized.copy(identity = recognized.identity + distinct?.let { ":$it" }.orEmpty())
        return SwedishVariant(row.id, row.sourceId, stable, raw, name, row.number) to recognition
    }

    private class Scan(val candidates: List<SwedishVariant>, val ended: Boolean, val scanned: Int,
        val fingerprint: Long, val recognitions: List<RowRecognition>)

    /** The bounded catalog scan; with [cached], names come from disk instead of being recognized. */
    private suspend fun scan(scopedSources: List<Long>, hiddenItems: Map<String, *>, forbidden: Set<Long>,
        categoryNames: Map<Long, String>, now: Long, cached: SwedishLibraryDiskCache.Entry?): Scan {
        val candidates = ArrayList<SwedishVariant>()
        val recognitions = ArrayList<RowRecognition>()
        var fingerprint = CatalogFingerprint.START
        var last = 0L; var scanned = 0; var ended = false
        val marks = scopedSources.joinToString(",") { "?" }
        while (scanned < 100_000 && candidates.size < 4096) {
            currentCoroutineContext().ensureActive()
            val page = ArrayList<CatalogRow>(400)
            db.readCatalog(
                "SELECT id,sourceId,remoteId,name,number,categoryId,epgChannelId FROM channels WHERE sourceId IN ($marks) AND id > ? AND trim(streamUrl)!='' ORDER BY id LIMIT 400",
                (scopedSources + last).toTypedArray()) { cursor ->
                while (cursor.moveToNext()) page += CatalogRow(cursor.getLong(0), cursor.getLong(1),
                    if (cursor.isNull(2)) null else cursor.getString(2), cursor.getString(3),
                    if (cursor.isNull(4)) null else cursor.getInt(4), if (cursor.isNull(5)) null else cursor.getLong(5),
                    if (cursor.isNull(6)) null else cursor.getString(6))
            }
            val count = page.size
            scanned += count
            if (count > 0) last = page.last().id
            for (row in page) fingerprint = CatalogFingerprint.add(fingerprint, row.id, row.sourceId, row.remoteId,
                row.name, row.number, row.categoryId, row.epg)
            // Name recognition is the scan's cost (roadmap A2h), and each row is independent: split
            // the page over the CPU cores, then keep the rows in id order exactly as before.
            val results = if (cached != null) page.map { row -> variantOf(row, hiddenItems, forbidden, categoryNames, now, cached) }
                else recognizeInParallel(page) { row -> variantOf(row, hiddenItems, forbidden, categoryNames, now, null) }
            for ((variant, recognition) in results) {
                if (recognition != null && (recognition.broadcaster != null || recognition.ppvPossible)) recognitions += recognition
                if (variant != null && candidates.size < 4096) candidates += variant
            }
            if (count < 400) { ended = true; break }
        }
        return Scan(candidates, ended, scanned, fingerprint, recognitions)
    }

    suspend fun library(profile: Long, sources: List<Long>, choices: SwedishChoices): SwedishLibrary =
        catalogReads.withLock { readLibrary(profile, sources, choices) }

    private class AccessRead(val access: Access, val hiddenItems: Map<String, *>,
        val categories: List<tv.own.owntv.core.database.entity.CategoryEntity>) {
        val diskKey get() = SwedishLibraryDiskCache.key(access.profile, access.owner, access.kids, access.sources,
            access.forbidden, access.hidden)
    }

    /** Who may see what: the profile's live sources, hidden items and locked/adult categories. Null = nothing. */
    private suspend fun readAccess(profile: Long, sources: List<Long>): AccessRead? {
        val permitted = db.sourceDao().observeForProfile(profile).first().filter { it.syncLive }.map { it.id }.toSet()
        val scopedSources = sources.filter { it in permitted }
        if (scopedSources.isEmpty()) return null
        val cust = customize.observe(profile, MediaType.LIVE).first()
        val categories = db.categoryDao().observe(scopedSources, MediaType.LIVE).first()
        val owner = db.profileDao().getById(profile)?.takeIf { profile >= 0 } ?: return null
        // The category snapshot already contains the names. Reuse Core's exact policy rather
        // than re-reading the same profile/category for every category (including adult users).
        val forbidden = tv.own.owntv.core.content.AdultCategoryClassifier.hiddenCategoryIds(
            categories, cust.hiddenCategories, owner.isKids)
        return AccessRead(Access(profile, owner.createdAt, owner.isKids, scopedSources,
            forbidden, cust.hiddenItems.keys.toSet()), cust.hiddenItems, categories)
    }

    /**
     * Roadmap A2h-c: the last library saved on disk for exactly this access, without reading the
     * catalog rows. Only for a first picture: the caller must follow it with [library], which
     * verifies every row, and use that result. Access is always read live, so a source, category or
     * item the profile may no longer see changes the key and gives null. Null when there is no match.
     */
    suspend fun lastSavedLibrary(profile: Long, sources: List<Long>, choices: SwedishChoices): SwedishLibrary? =
        withContext(Dispatchers.IO) {
            val read = readAccess(profile, sources) ?: return@withContext null
            val saved = diskCache.load(read.diskKey)?.variants ?: return@withContext null
            SwedishLibrary(SwedishChannels.group(saved.variants, choices.order, choices.hidden), saved.bounded)
        }

    private suspend fun readLibrary(profile: Long, sources: List<Long>, choices: SwedishChoices): SwedishLibrary = withContext(Dispatchers.IO) {
        val beforeAccess = catalogStamp()
        val read = readAccess(profile, sources) ?: return@withContext SwedishLibrary(emptyList())
        val access = read.access
        val scopedSources = access.sources
        val forbidden = access.forbidden
        val categories = read.categories
        val hiddenItems = read.hiddenItems
        val revision = if (beforeAccess == null) null else catalogStamp()
        projection?.takeIf { revision != null && beforeAccess == revision && it.access == access && it.revision == revision }?.let {
            return@withContext SwedishLibrary(SwedishChannels.group(it.variants, choices.order, choices.hidden), it.bounded)
        }
        val categoryNames = categories.associate { it.id to it.name }
        val now = System.currentTimeMillis()
        // Roadmap A2h: a cold start reuses the last scan's recognized names from disk when the
        // catalog rows, the access (profile, sources, hidden/locked categories) and the app version
        // are unchanged. The rows are still read and fingerprinted; anything off means a full scan.
        val diskKey = read.diskKey
        val disk = diskCache.load(diskKey)
        val fromDisk = disk?.let { scan(scopedSources, hiddenItems, forbidden, categoryNames, now, it) }
            ?.takeIf { it.fingerprint == disk.fingerprint && it.scanned == disk.scanned && it.ended == disk.ended }
        val result = fromDisk ?: scan(scopedSources, hiddenItems, forbidden, categoryNames, now, null)
        // Saved again when the result differs from the file (a new scan, or a pay-per-view slot that
        // began or ended), so the next start's first picture is this verified library.
        val saved = SwedishLibraryDiskCache.Variants(result.candidates.toList(), !result.ended)
        if (fromDisk == null || disk?.variants != saved) diskCache.save(diskKey, SwedishLibraryDiskCache.Entry(
            result.fingerprint, result.scanned, result.ended,
            result.recognitions.mapNotNull { r -> r.broadcaster?.let { r.id to it } }.toMap(),
            result.recognitions.filter { it.ppvPossible }.map { it.id }.toSet(), saved))
        if (firstLibraryRead.compareAndSet(false, true)) tv.own.owntv.core.util.Perf.stamp(
            if (fromDisk != null) "library-from-disk" else "library-scanned")
        val candidates = result.candidates
        val ended = result.ended
        // National and regional services are independently selectable. A region's presence or
        // source count is not evidence of stream health and must never hide the national service.
        if (revision != null && beforeAccess == revision && catalogStamp() == revision) projection = Projection(access, revision, candidates.toList(), !ended)
        else projection = null // A concurrent import/revocation must never seed a reusable snapshot.
        SwedishLibrary(SwedishChannels.group(candidates, choices.order, choices.hidden), !ended)
    }
}

private val recognitionThreads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)

/** [transform] on every row, spread over up to four cores; the result keeps [rows]' order. */
internal suspend fun <T, R> recognizeInParallel(rows: List<T>, transform: (T) -> R): List<R> {
    if (rows.size < 64 || recognitionThreads == 1) return rows.map(transform)
    val size = (rows.size + recognitionThreads - 1) / recognitionThreads
    return kotlinx.coroutines.coroutineScope {
        rows.chunked(size).map { chunk -> async(Dispatchers.Default) { chunk.map(transform) } }.awaitAll().flatten()
    }
}
