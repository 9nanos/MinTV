package tv.own.owntv.performance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import java.io.File
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.model.MediaType

/**
 * Made-up films and series with generated posters, so the Film/Serier/Sök captures show pictures and
 * D-pad scrolling there is measurable. Posters are small PNGs in the app's own files (absolute paths,
 * no network); titles are invented. Only for the guarded synthetic performance profile.
 */
internal object SyntheticVodLibrary {
    const val MOVIES = 200
    const val SERIES = 100
    const val FIRST_MOVIE_ID = 9920000L
    const val FIRST_SERIES_ID = 9930000L
    private val palette = intArrayOf(0xFF2B4C7E.toInt(), 0xFF7E2B4C.toInt(), 0xFF2B7E5E.toInt(), 0xFF7E5E2B.toInt(),
        0xFF4C2B7E.toInt(), 0xFF2B6A7E.toInt(), 0xFF6A7E2B.toInt(), 0xFF7E3A2B.toInt())
    private val words = listOf("Midnatt", "Kustvägen", "Norrsken", "Stormen", "Vinterljus", "Skuggan", "Fyren", "Ödemarken",
        "Sista tåget", "Isvägen", "Hamnen", "Gränsen", "Silverskogen", "Ekot", "Dimman", "Stjärnfallet")

    fun movieTitle(i: Int) = "${words[i % words.size]} ${i / words.size + 1}"
    fun seriesTitle(i: Int) = "${words[(i + 5) % words.size]}: säsongen ${i / words.size + 1}"

    /** A 2:3 poster with a flat colour, a darker band and the title: what a real cover reads like from the sofa. */
    fun poster(app: Context, key: String, title: String, seed: Int): String {
        val dir = File(app.filesDir, "synthetic-posters").apply { mkdirs() }
        val file = File(dir, "$key.png")
        if (!file.exists()) {
            val bitmap = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(palette[seed % palette.size])
            canvas.drawRect(0f, 190f, 200f, 300f, Paint().apply { color = 0x66000000 })
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 22f; isFakeBoldText = true }
            title.split(' ').fold(mutableListOf("")) { lines, word ->
                if ((lines.last() + " " + word).trim().length > 14) lines.add(word) else lines[lines.lastIndex] = (lines.last() + " " + word).trim()
                lines
            }.take(3).forEachIndexed { line, s -> canvas.drawText(s, 14f, 226f + line * 26f, text) }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        return file.absolutePath
    }

    suspend fun seed(app: Context, db: OwnTVDatabase, source: Long) {
        if (db.movieDao().getById(FIRST_MOVIE_ID) != null) return
        val (movieA, movieB, seriesA, seriesB) = db.categoryDao().insertAll(listOf(
            CategoryEntity(sourceId = source, mediaType = MediaType.MOVIE, name = "Syntetiska filmer: drama", sortOrder = 0),
            CategoryEntity(sourceId = source, mediaType = MediaType.MOVIE, name = "Syntetiska filmer: spänning", sortOrder = 1),
            CategoryEntity(sourceId = source, mediaType = MediaType.SERIES, name = "Syntetiska serier: drama", sortOrder = 0),
            CategoryEntity(sourceId = source, mediaType = MediaType.SERIES, name = "Syntetiska serier: dokumentär", sortOrder = 1)))
        val now = System.currentTimeMillis()
        for (batch in (0 until MOVIES).chunked(50)) db.movieDao().insertAll(batch.map { i ->
            MovieEntity(id = FIRST_MOVIE_ID + i, sourceId = source, categoryId = if (i % 2 == 0) movieA else movieB,
                name = movieTitle(i), posterUrl = poster(app, "m$i", movieTitle(i), i), year = 1990 + i % 35,
                rating = 5.0 + (i % 40) / 10.0, durationSecs = 5400 + i % 30 * 60, streamUrl = "http://127.0.0.1:9/vod/$i",
                remoteId = "synthetic-movie-$i", addedAt = now - i * 3_600_000L, sortOrder = i)
        })
        for (batch in (0 until SERIES).chunked(50)) db.seriesDao().insertSeries(batch.map { i ->
            SeriesEntity(id = FIRST_SERIES_ID + i, sourceId = source, categoryId = if (i % 2 == 0) seriesA else seriesB,
                name = seriesTitle(i), posterUrl = poster(app, "s$i", seriesTitle(i), i + 3), year = 2000 + i % 25,
                rating = 6.0 + (i % 30) / 10.0, remoteId = "synthetic-series-$i", addedAt = now - i * 7_200_000L, sortOrder = i)
        })
    }
}
