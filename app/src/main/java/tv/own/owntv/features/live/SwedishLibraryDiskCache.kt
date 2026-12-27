package tv.own.owntv.features.live

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Roadmap A2h: the recognized channel names of the last catalog scan, kept between app starts so a
 * cold start does not run name recognition over every channel again.
 *
 * Only a hint. [SwedishChannelStore] still reads and fingerprints every scanned row, re-checks access,
 * and runs the time-dependent PPV check live; a missing, broken, old or mismatching file just means
 * a normal scan. A2h-c: the file also holds the last verified library ([Variants]) so Home can draw
 * its first picture before that check, and then replaces it with the checked result. The file holds channel ids, names and recognition results: no stream URLs, sources'
 * addresses or logins. It lives in `noBackupFilesDir`, so it never follows a backup.
 */
internal class SwedishLibraryDiskCache(private val file: File) {
    class Entry(val fingerprint: Long, val scanned: Int, val ended: Boolean,
        val names: Map<Long, SwedishName>, val ppv: Set<Long>, val variants: Variants? = null)

    /** The library's channels as last verified, in scan order, and whether the scan hit its cap. */
    data class Variants(val variants: List<SwedishVariant>, val bounded: Boolean)

    fun load(key: String): Entry? = runCatching {
        if (!file.isFile || file.length() > MAX_BYTES) return null
        val o = JSONObject(file.readText())
        if (o.getInt("v") != FORMAT || o.getString("key") != key) return null
        val names = HashMap<Long, SwedishName>()
        val rows = o.getJSONArray("names")
        for (i in 0 until rows.length()) {
            val r = rows.getJSONArray(i)
            names[r.getLong(0)] = SwedishName(r.getString(1), r.getString(2), ChannelQuality.valueOf(r.getString(3)),
                SwedishCollection.valueOf(r.getString(4)), r.getInt(5))
        }
        val ppvRows = o.getJSONArray("ppv")
        val ppv = HashSet<Long>(ppvRows.length() * 2)
        for (i in 0 until ppvRows.length()) ppv += ppvRows.getLong(i)
        val variants = o.optJSONArray("variants")?.let { rows ->
            val list = ArrayList<SwedishVariant>(rows.length())
            for (i in 0 until rows.length()) {
                val r = rows.getJSONArray(i)
                list += SwedishVariant(r.getLong(0), r.getLong(1), r.getString(2), r.getString(3),
                    SwedishName(r.getString(4), r.getString(5), ChannelQuality.valueOf(r.getString(6)),
                        SwedishCollection.valueOf(r.getString(7)), r.getInt(8)),
                    if (r.isNull(9)) null else r.getInt(9))
            }
            Variants(list, o.getBoolean("bounded"))
        }
        Entry(o.getLong("fp"), o.getInt("scanned"), o.getBoolean("ended"), names, ppv, variants)
    }.getOrNull()

    fun save(key: String, entry: Entry) {
        runCatching {
            val names = JSONArray()
            for ((id, n) in entry.names) names.put(JSONArray().put(id).put(n.identity).put(n.label)
                .put(n.quality.name).put(n.collection.name).put(n.order))
            val json = JSONObject().put("v", FORMAT).put("key", key).put("fp", entry.fingerprint)
                .put("scanned", entry.scanned).put("ended", entry.ended).put("names", names)
                .put("ppv", JSONArray(entry.ppv.toList()))
            entry.variants?.let { saved ->
                val rows = JSONArray()
                for (v in saved.variants) rows.put(JSONArray().put(v.id).put(v.sourceId).put(v.stableKey).put(v.rawName)
                    .put(v.name.identity).put(v.name.label).put(v.name.quality.name).put(v.name.collection.name)
                    .put(v.name.order).put(v.number ?: JSONObject.NULL))
                json.put("variants", rows).put("bounded", saved.bounded)
            }
            val text = json.toString()
            if (text.length > MAX_BYTES) { file.delete(); return }
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(file)) tmp.delete()
        }
    }

    companion object {
        private const val FORMAT = 2
        private const val MAX_BYTES = 4L * 1024 * 1024

        /** Everything besides the rows that decides the result: app version (the recognizer), and access. */
        fun key(profile: Long, owner: Long, kids: Boolean, sources: List<Long>, forbidden: Set<Long>,
            hidden: Set<String>, version: Int = tv.own.owntv.BuildConfig.VERSION_CODE): String {
            var h = CatalogFingerprint.START
            for (item in hidden.sorted()) h = CatalogFingerprint.text(h, item)
            return listOf(version, profile, owner, kids, sources.joinToString(","),
                forbidden.sorted().joinToString(","), hidden.size, h).joinToString("|")
        }
    }
}

/** FNV-1a (64-bit) over the scanned columns; any changed, added or removed row changes it. */
internal object CatalogFingerprint {
    const val START = -0x340d631b7bdddcdbL
    private const val PRIME = 0x100000001b3L

    private fun mix(h: Long, v: Long): Long {
        var x = h
        for (shift in 0 until 64 step 8) x = (x xor ((v ushr shift) and 0xff)) * PRIME
        return x
    }

    fun text(h: Long, s: String?): Long {
        if (s == null) return mix(h, -1L)
        var x = mix(h, s.length.toLong())
        for (c in s) x = (x xor c.code.toLong()) * PRIME
        return x
    }

    fun add(h: Long, id: Long, sourceId: Long, remoteId: String?, name: String, number: Int?, categoryId: Long?, epg: String?): Long {
        var x = mix(h, id)
        x = mix(x, sourceId)
        x = text(x, remoteId)
        x = text(x, name)
        x = mix(x, number?.toLong() ?: Long.MIN_VALUE)
        x = mix(x, categoryId ?: Long.MIN_VALUE)
        return text(x, epg)
    }
}
