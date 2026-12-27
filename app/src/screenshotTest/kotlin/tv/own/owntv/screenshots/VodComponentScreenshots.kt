package tv.own.owntv.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.features.discovery.DiscoveryCard
import tv.own.owntv.features.discovery.DiscoveryFeaturedHero
import tv.own.owntv.features.discovery.DiscoveryHero
import tv.own.owntv.features.discovery.DiscoveryKind
import tv.own.owntv.features.discovery.DiscoveryPosterRow
import tv.own.owntv.features.discovery.DiscoveryRow
import tv.own.owntv.features.home.VodScene
import tv.own.owntv.ui.theme.mpx

/*
 * D5: Filmer and Serier without film data (no backdrop, plot or poster), the state the owner's TV showed
 * before the film data came: the scene draws no empty plate, the featured hero is a low card, and the
 * posters carry no provider-rating word. Every title is made up.
 */

private fun film(id: Long, name: String, year: Int, rating: Double?) =
    DiscoveryCard(id, 1, "1:exempel-$id", MetadataType.MOVIE, name, null, year, id, rating, setOf("Drama"), null)

private val films = listOf(film(1, "Kustvägen", 2019, 7.4), film(2, "Midnatt i hamnen", 2021, 6.8),
    film(3, "Norrsken över fjället", 2016, null), film(4, "Sista tåget", 2023, 8.1), film(5, "Vinterljus", 2012, 6.2))

@PreviewTest
@Preview(name = "dark", device = TV, uiMode = DARK, locale = SV)
@Composable
fun VodSceneWithoutFilmDataScreenshot() = Shot(width = 1760.mpx) {
    VodScene(films[0], "Mina filmer")
}

@PreviewTest
@Preview(name = "dark", device = TV, uiMode = DARK, locale = SV)
@Composable
fun FeaturedHeroWithoutFilmDataScreenshot() = Shot(width = 1760.mpx) {
    DiscoveryFeaturedHero(DiscoveryHero(films[3]), "Spela", {}, {})
}

@PreviewTest
@Preview(name = "dark", device = TV, uiMode = DARK, locale = SV)
@Preview(name = "dark-font130", device = TV, uiMode = DARK, locale = SV, fontScale = LARGE_FONT)
@Composable
fun PosterRowWithoutFilmDataScreenshot() = Shot(width = 1760.mpx) {
    DiscoveryPosterRow(DiscoveryRow(DiscoveryKind.RECENT, films), MetadataType.MOVIE, null, {})
}
