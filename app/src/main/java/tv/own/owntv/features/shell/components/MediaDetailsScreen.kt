package tv.own.owntv.features.shell.components

import tv.own.owntv.ui.theme.stageTone
import tv.own.owntv.ui.theme.LocalStagePalette
import androidx.compose.runtime.Immutable

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.testTag
import tv.own.owntv.ui.format.localizedInteger
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import tv.own.owntv.R
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.theme.gradientWash

/**
 * Read-only, already-merged data for the [MediaDetailsScreen] window. The caller applies the
 * provider/TMDB merge and builds image.tmdb.org URLs, so this window is source-agnostic and reused for
 * movie / series / episode.
 */
@Immutable
data class MediaDetailsUi(
    val title: String,
    val subtitle: String? = null,       // e.g. "S2 · E5 · aired 2019-04-14"
    val backdropUrl: String? = null,    // 16:9 hero
    val logoUrl: String? = null,        // title-logo artwork; null means "draw the title as text"
    val posterUrl: String? = null,      // 2:3 poster (or 16:9 still for episodes)
    val metaLine: String = "",          // "2026 · ★ 7.6 · 2h 10m"
    val genres: List<String> = emptyList(),
    val plot: String? = null,
    val cast: List<tv.own.owntv.core.metadata.CastMember> = emptyList(),
    /** Filmserier: the film series this film is part of, every film of it; null when none is known. */
    val series: MediaSeriesUi? = null,
    /** Mer som den här: recommended films the provider has; empty for none. */
    val similar: List<MediaSeriesPart> = emptyList(),
    /** F2 En film, en bricka: every copy of this film the profile may play, the profile's best first; empty below two. */
    val versions: List<MediaVersion> = emptyList(),
    /** Seconds left to watch, from where the profile stopped; shown as "1 h 52 min · slutar 22:47". */
    val remainingSecs: Long? = null,
)

/** A film series on the details page: its short name ("James Bond") and its films in release order. */
/** F2: one playable copy of the open film (its provider name, tags and all), for the page's version picker. */
data class MediaVersion(val label: String, val movieId: Long)

data class MediaSeriesUi(val name: String, val parts: List<MediaSeriesPart>)

/**
 * One film of a series: [have] when the provider has it, [seen] when finished, [current] for this film.
 * [movieId] is the provider's copy to open; null when it lacks the film (or for the open film itself).
 */
data class MediaSeriesPart(val title: String, val year: Int?, val posterUrl: String?, val have: Boolean,
    val seen: Boolean, val current: Boolean, val movieId: Long? = null)

/** Where the open film stands in its series: "part 14 of 25", and the next film the provider has. */
internal object SeriesPlace {
    /** 1-based position of the open film and the series' length; null when the open film is not in it. */
    fun position(parts: List<MediaSeriesPart>): Pair<Int, Int>? =
        parts.indexOfFirst { it.current }.takeIf { it >= 0 }?.let { it + 1 to parts.size }

    /** The first later film that can be opened; null at the end or when the rest are missing. */
    fun next(parts: List<MediaSeriesPart>): MediaSeriesPart? {
        val at = parts.indexOfFirst { it.current }
        return if (at < 0) null else parts.drop(at + 1).firstOrNull { it.movieId != null }
    }
}

/**
 * Merged provider/TMDB details as a Stage page in its own full-screen window: the backdrop edge to edge,
 * fading into the page, then the eyebrow (episode line), the title 64/800, the meta line, genres as
 * tags, overview and cast. Up/Down scroll, Back exits; optional Play/Back controls stay visible
 * while scrolling. Read-only callers retain the original page focus and navigation.
 */
@Composable
fun MediaDetailsScreen(details: MediaDetailsUi, onExit: () -> Unit, modifier: Modifier = Modifier,
    onPlay: (() -> Unit)? = null, playLabel: String? = null,
    /** Opens another film of the series; its poster is focusable only when this is set and it has a movieId. */
    onOpenPart: ((MediaSeriesPart) -> Unit)? = null,
    onPlayVersion: ((MediaVersion) -> Unit)? = null) {
    var choosingVersion by remember { mutableStateOf(false) }
    if (choosingVersion && onPlayVersion != null) VersionPicker(details.versions, { choosingVersion = false; onPlayVersion(it) }, { choosingVersion = false })
    val scroll = rememberScrollState()
    val focus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val scope = tv.own.owntv.core.coroutines.rememberScreenScope("MediaDetailsScreen")
    val partFocus = remember { FocusRequester() }
    var pageFocused by remember { androidx.compose.runtime.mutableStateOf(false) }
    var playFocused by remember { androidx.compose.runtime.mutableStateOf(false) }
    val openable = onOpenPart != null && details.series?.parts?.any { it.movieId != null } == true
    // Filmserier: where the series grid sits on screen; once it is in view, ▼ steps into its posters.
    var gridTop by remember { androidx.compose.runtime.mutableStateOf(Float.MAX_VALUE) }
    val screenH = with(androidx.compose.ui.platform.LocalDensity.current) {
        androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp.toPx()
    }
    val step = 260f
    val onKey: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = onKey@{ e ->
        // Back is taken here: on the page's own focus node it would otherwise be spent as a focus exit,
        // which the trap cancels, and the window would never close. Closed on release.
        if (e.key == Key.Back) {
            if (e.type == KeyEventType.KeyUp) onExit()
            return@onKey true
        }
        if (e.type != KeyEventType.KeyDown) return@onKey false
        when (e.key) {
            Key.DirectionDown -> {
                if (!(openable && gridTop < screenH * 0.8f && runCatching { partFocus.requestFocus() }.isSuccess)) {
                    scope.launch { scroll.animateScrollBy(step) }
                }
                true
            }
            Key.DirectionUp -> { scope.launch { scroll.animateScrollBy(-step) }; true }
            // ◀▶ steps into the series' posters (the films the provider has), when there are any.
            Key.DirectionLeft, Key.DirectionRight -> pageFocused && openable && runCatching { partFocus.requestFocus() }.isSuccess
            else -> false
        }
    }
    val page = stageTone(tv.own.owntv.ui.theme.StageSurfaces.Background, LocalStagePalette.current.page) // Min TV dark + upstream light theme
    // No film data (no backdrop, plot, series, similar or cast): Play sits right under the title,
    // not at the foot of an empty page.
    val sparse = mediaDetailsSparse(details)
    tv.own.owntv.ui.components.OwnTVPopup(onDismissRequest = onExit, stageLayout = true, stageScaled = false) {
        // Keyed on the title: opening another film of the series in this same window starts it over —
        // back at the top with Play focused — instead of leaving focus on a poster that just went away.
        LaunchedEffect(details.title) {
            scroll.scrollTo(0)
            // The window may not take focus on its first frames, and the default then lands on Back (seen
            // on a TV, beta 5): ask again until Play (or the page) really holds it, for at most a second.
            val target = if (onPlay != null) playFocus else focus
            for (attempt in 0 until 20) {
                kotlinx.coroutines.delay(if (attempt == 0) 60L else 50L)
                runCatching { target.requestFocus() }
                if (if (onPlay != null) playFocused else pageFocused) break
            }
        }
        Box(modifier.fillMaxSize().background(page).trapAllFocusExit()) {
            if (!details.backdropUrl.isNullOrBlank()) {
                AsyncImage(
                    model = details.backdropUrl, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                )
            }
                        // A light picture still has to carry white text: a general dim, then the fade into the page.
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(page.copy(alpha = 0.35f)))
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).gradientWash(vertical = true, 0.2f to Color.Transparent, 0.8f to page))
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).gradientWash(vertical = false, 0f to page.copy(alpha = 0.85f), 0.6f to Color.Transparent))
            Column(
                // A sparse page with Play has nothing to scroll: Play and Back are the only focus targets (not
                // nested in a focusable page, which kept Play from taking the first focus).
                (if (sparse && onPlay != null) Modifier.fillMaxSize()
                else Modifier.fillMaxSize().focusRequester(focus).onFocusChanged { pageFocused = it.isFocused }.onKeyEvent(onKey).focusable().verticalScroll(scroll))
                    .padding(start = 120.mpx, end = 120.mpx, top = if (details.backdropUrl.isNullOrBlank()) 64.mpx else 200.mpx, bottom = if (onPlay != null) 160.mpx else 80.mpx),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(36.mpx), verticalAlignment = Alignment.Bottom) {
                    if (!details.posterUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = details.posterUrl, contentDescription = null, contentScale = ContentScale.Crop,
                            // Without a backdrop the poster is the page's picture: larger, so the page is not empty.
                            modifier = Modifier.width(if (details.backdropUrl.isNullOrBlank()) 300.mpx else 220.mpx).aspectRatio(2f / 3f).clip(RoundedCornerShape(20.mpx)),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        if (!details.subtitle.isNullOrBlank()) {
                            Text(details.subtitle, style = stageText(18, 800, 0.08.em), color = stageAccent.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(details.title, style = stageText(64, 800, (-1.5).mpxSp), color = StageColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.mpx))
                        if (details.metaLine.isNotBlank()) {
                            Text(details.metaLine, style = stageText(22, 600), color = StageColors.ItemText, modifier = Modifier.padding(top = 12.mpx))
                        }
                        details.remainingSecs?.let { left -> EndsAtLine(left) }
                        if (details.genres.isNotEmpty()) {
                            FlowRow(Modifier.padding(top = 16.mpx), horizontalArrangement = Arrangement.spacedBy(10.mpx), verticalArrangement = Arrangement.spacedBy(10.mpx)) {
                                details.genres.forEach { tv.own.owntv.ui.stage.StageTag(it) }
                            }
                        }
                    }
                }
                if (sparse) onPlay?.let { play ->
                    Row(Modifier.padding(top = 48.mpx).onKeyEvent(onKey), horizontalArrangement = Arrangement.spacedBy(16.mpx)) {
                        DetailsActions(playLabel, play, playFocus, onExit, if (onOpenPart != null) details.series?.parts?.let(SeriesPlace::next) else null, onOpenPart,
                        versions = { Versions(details, onPlayVersion) { choosingVersion = true } }) { playFocused = it }
                    }
                }
                if (!details.plot.isNullOrBlank()) {
                    DetailsLabel(stringResource(R.string.content_media_overview))
                    Text(details.plot, style = stageText(21, 400).copy(lineHeight = (21 * 1.55f).mpxSp), color = StageColors.ItemText, modifier = Modifier.widthIn(max = 1300.mpx))
                }
                details.series?.takeIf { it.parts.size >= 2 }?.let { series ->
                    DetailsLabel(stringResource(R.string.mintv_details_series, series.name))
                    SeriesPlace.position(series.parts)?.let { (at, of) ->
                        Text(stringResource(R.string.mintv_details_series_place, localizedInteger(at), localizedInteger(of)),
                            style = stageText(18, 600), color = StageColors.ItemText, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 12.mpx))
                    }
                    SeriesGrid(series.parts, partFocus.takeIf { openable }, onOpenPart,
                        Modifier.onGloballyPositioned { gridTop = it.positionInWindow().y }) { key ->
                        // ▲▼ on a poster: back to Play (or the page), which scrolls as before.
                        runCatching { (if (onPlay != null) playFocus else focus).requestFocus() }
                        scope.launch { scroll.animateScrollBy(if (key == Key.DirectionDown) step else -step) }
                    }
                }
                if (details.similar.size >= 2) {
                    DetailsLabel(stringResource(R.string.mintv_details_similar))
                    SeriesGrid(details.similar)
                }
                if (details.cast.isNotEmpty()) {
                    DetailsLabel(stringResource(R.string.content_media_cast))
                    CastGrid(details.cast)
                }
                // The Back button says it already; the hint is only for the read-only page.
                if (onPlay == null) Text(stringResource(R.string.content_media_press_back), style = stageText(18, 600), color = StageColors.Dim, modifier = Modifier.padding(top = 40.mpx))
            }
            if (!sparse) onPlay?.let { play ->
                Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(page)
                    .padding(start = 120.mpx, end = 120.mpx, top = 18.mpx, bottom = 28.mpx)
                    .onKeyEvent(onKey), horizontalArrangement = Arrangement.spacedBy(16.mpx)) {
                    DetailsActions(playLabel, play, playFocus, onExit, if (onOpenPart != null) details.series?.parts?.let(SeriesPlace::next) else null, onOpenPart,
                        versions = { Versions(details, onPlayVersion) { choosingVersion = true } }) { playFocused = it }
                }
            }
        }
    }
}

/** True when the page has nothing below the title: no backdrop, plot, film series, similar films or cast. */
internal fun mediaDetailsSparse(details: MediaDetailsUi): Boolean =
    details.backdropUrl.isNullOrBlank() && details.plot.isNullOrBlank() && (details.series?.parts?.size ?: 0) < 2 &&
        details.similar.size < 2 && details.cast.isEmpty()

/** Play and Back, boxed; Play takes [playFocus]. */
@Composable
private fun DetailsActions(playLabel: String?, onPlay: () -> Unit, playFocus: FocusRequester, onExit: () -> Unit,
    next: MediaSeriesPart?, onOpenPart: ((MediaSeriesPart) -> Unit)?, versions: @Composable () -> Unit = {}, onPlayFocus: (Boolean) -> Unit) {
    tv.own.owntv.ui.stage.StageTool(playLabel ?: stringResource(R.string.content_play),
        boxed = true, modifier = Modifier.focusRequester(playFocus).onFocusChanged { onPlayFocus(it.isFocused) }.testTag("details-play"), onClick = onPlay)
    // Filmserier: the next film of the series the provider has, one press from Play.
    if (next != null) tv.own.owntv.ui.stage.StageTool(stringResource(R.string.mintv_details_series_next, next.title),
        boxed = true, modifier = Modifier.testTag("details-series-next"), onClick = { onOpenPart?.invoke(next) })
    versions()
    tv.own.owntv.ui.stage.StageTool(stringResource(R.string.mintv_back), boxed = true, onClick = onExit)
}

/** F2: the film's other copies (language, 4K), one press away instead of one card each. */
@Composable
private fun Versions(details: MediaDetailsUi, onPlayVersion: ((MediaVersion) -> Unit)?, onChoose: () -> Unit) {
    if (onPlayVersion != null && details.versions.size >= 2) tv.own.owntv.ui.stage.StageTool(
        pluralStringResource(R.plurals.search_copies, details.versions.size, details.versions.size),
        boxed = true, modifier = Modifier.testTag("details-versions"), onClick = onChoose)
}

/** A section label on the details page ("OVERVIEW", "CAST"): 15/800 caps, dim. */
@Composable
private fun DetailsLabel(text: String) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    Text(text.uppercase(locale), style = stageText(15, 800, 0.13.em), color = StageColors.Dim, modifier = Modifier.padding(top = 44.mpx, bottom = 14.mpx))
}

/**
 * The series' films as posters that wrap like the cast: not focusable, so Up/Down keeps scrolling the
 * page. A film the provider lacks is dimmed and says so; the open film and the seen ones are marked.
 */
@Composable
private fun SeriesGrid(parts: List<MediaSeriesPart>, firstFocus: FocusRequester? = null,
    onOpen: ((MediaSeriesPart) -> Unit)? = null, modifier: Modifier = Modifier, onVertical: (Key) -> Unit = {}) {
    val missing = stringResource(R.string.mintv_details_series_missing)
    val here = stringResource(R.string.mintv_details_series_current)
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(28.mpx), verticalArrangement = Arrangement.spacedBy(24.mpx)) {
        val first = parts.indexOfFirst { it.movieId != null }
        parts.forEachIndexed { i, part ->
            val opens = onOpen != null && part.movieId != null
            tv.own.owntv.ui.stage.StagePoster(
                title = part.title, onClick = { if (opens) onOpen?.invoke(part) }, width = 150.mpx, height = 225.mpx,
                modifier = Modifier
                    .then(if (i == first && firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier)
                    .focusProperties { canFocus = opens }
                    .then(if (opens) Modifier.testTag("details-series-part-${part.movieId}") else Modifier)
                    .onPreviewKeyEvent { e ->
                        val vertical = e.key == Key.DirectionUp || e.key == Key.DirectionDown
                        if (vertical && e.type == KeyEventType.KeyDown) onVertical(e.key)
                        vertical
                    }
                    .alpha(if (part.have) 1f else 0.45f),
                compact = true,
                line = when {
                    part.current -> here
                    !part.have -> missing
                    else -> part.year?.toString()
                },
                watched = part.seen,
            ) {
                if (!part.posterUrl.isNullOrBlank()) {
                    AsyncImage(model = part.posterUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

/**
 * Cast as photo + name cards that wrap onto as many lines as needed.
 *
 * Non-focusable by design: the page is scroll-only with no inner focus targets (it owns focus and turns
 * Up/Down into a scroll), so a focusable row would break its D-pad model. Wrapping instead of scrolling
 * sideways keeps every credited actor reachable with the same Up/Down that scrolls the rest.
 *
 * The photos come straight from TMDB's image CDN, which needs no API key and does not touch the metadata
 * service, so showing them costs nothing against anyone's allowance.
 */
@Composable
private fun CastGrid(cast: List<tv.own.owntv.core.metadata.CastMember>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(28.mpx), verticalArrangement = Arrangement.spacedBy(24.mpx)) {
        cast.forEach { member ->
            Column(Modifier.width(132.mpx), horizontalAlignment = Alignment.CenterHorizontally) {
                val photo = tv.own.owntv.core.metadata.MetadataImages.profile(member.profilePath)
                Box(
                    Modifier.size(112.mpx).clip(RoundedCornerShape(56.mpx)).background(StageColors.Ink.copy(alpha = 0.06f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (photo != null) {
                        AsyncImage(model = photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        // Plenty of credited actors have no TMDB photo; initials read better than a gap.
                        Text(
                            member.name.split(' ').mapNotNull { it.firstOrNull() }.take(2).joinToString("").uppercase(),
                            style = stageText(26, 800), color = StageColors.Muted,
                        )
                    }
                }
                Text(
                    member.name, style = stageText(16, 600), color = StageColors.ItemText,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 10.mpx),
                )
            }
        }
    }
}

/** "1 h 52 min · slutar 22:47": what is left, and when it ends if started now. Moves once a minute. */
@Composable
private fun EndsAtLine(remainingSecs: Long) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val now by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
        while (true) {
            kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L)
            value = System.currentTimeMillis()
        }
    }
    val h = (remainingSecs / 3600).toInt()
    val m = ((remainingSecs % 3600) / 60).toInt()
    val left = if (h > 0) stringResource(R.string.content_duration_hours, h, m) else stringResource(R.string.content_duration_minutes, m)
    val end = android.text.format.DateFormat.getTimeFormat(context)
        .format(java.util.Date(tv.own.owntv.features.movies.FilmEnds.endsAtMs(now, remainingSecs)))
    Text(stringResource(R.string.mintv_details_ends_at, left, end), style = stageText(22, 600), color = StageColors.ItemText,
        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.mpx))
}

/** F2: the open film's copies, the profile's best first; OK plays that copy. */
@Composable
private fun VersionPicker(versions: List<MediaVersion>, onSelect: (MediaVersion) -> Unit, onDismiss: () -> Unit) {
    val first = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        androidx.compose.runtime.LaunchedEffect(Unit) { androidx.compose.runtime.withFrameNanos { }; runCatching { first.requestFocus() } }
        Column(
            Modifier.width(760.mpx).background(tv.own.owntv.ui.theme.StageSurfaces.Background, RoundedCornerShape(14.mpx)).padding(28.mpx).testTag("details-version-picker"),
            verticalArrangement = Arrangement.spacedBy(14.mpx),
        ) {
            Text(stringResource(R.string.mintv_vod_choose_variant), style = stageText(26, 700), color = StageColors.Text)
            versions.forEachIndexed { index, v ->
                tv.own.owntv.ui.stage.StageTool(v.label, boxed = true,
                    modifier = if (index == 0) Modifier.focusRequester(first) else Modifier, onClick = { onSelect(v) })
            }
            tv.own.owntv.ui.stage.StageTool(stringResource(R.string.mintv_close), boxed = true, onClick = onDismiss)
        }
    }
}
