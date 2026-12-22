package tv.own.owntv.features.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class VodTitlesTest {
    private fun shows(expected: String, raw: String) = assertEquals(raw, expected, VodTitles.display(raw))

    @Test fun languageAndQualityPrefixesAreRemoved() {
        shows("Jakten på en mördare", "SE| Jakten på en mördare")
        shows("Dune: Part Two", "4K| Dune: Part Two")
        shows("Dune: Part Two", "SE | 4K | Dune: Part Two")
        shows("The Bear", "EN: The Bear")
        shows("Bron", "NF| Bron")
    }

    @Test fun qualityTagsAreRemovedButTheYearStays() {
        shows("Oppenheimer (2023)", "Oppenheimer (2023) [4K]")
        shows("Oppenheimer (2023)", "Oppenheimer (FHD) (2023)")
        shows("Interstellar", "Interstellar 4K")
        shows("Interstellar", "Interstellar - UHD")
        shows("Arn (2007)", "SE| Arn (2007) HEVC")
    }

    @Test fun realTitlesAreLeftAlone() {
        shows("Alien: Romulus", "Alien: Romulus")
        shows("Mission: Impossible", "Mission: Impossible")
        shows("M*A*S*H", "M*A*S*H")
        shows("Blade Runner 2049", "Blade Runner 2049")
        shows("Up", "  Up ")
        shows("HD 40468", "HD 40468")
    }

    @Test fun aTitleThatIsOnlyTagsKeepsTheProvidersSpelling() {
        shows("4K", "4K")
        shows("SE|", "SE|")
    }

    @Test
    fun providerDividersAreNoTitles() {
        listOf("▬▬▬ MOVIE: English ▬▬▬", "━━ MOVIE: Swedish ━━", "■ 4K MOVIES", "===== NEW =====", "##### MOVIE: IMDB TOP 250",
            "MOVIE: Oscar winners -----", "*** Christmas ***").forEach { assertTrue(it, VodTitles.isDivider(it)) }
    }

    @Test
    fun realTitlesWithMarksAreNoDividers() {
        listOf("M*A*S*H", "Wall-E", "#Alive", "SE| Dune", "Movie: Disney", "Mission: Impossible - Dead Reckoning", "", "--")
            .forEach { assertFalse(it, VodTitles.isDivider(it)) }
    }

    @Test fun bracketedLanguageSubtitleAndYearTagsLeaveTheTitle() {
        shows("Pizza Night", "Pizza Night [Multi-Subs] [2024]")
        shows("Pizza Night", "Pizza Night [Multi-Audio] [EN]")
        shows("Snöstormen", "Snöstormen [SE] [2025]")
        shows("Pizza Night (2024)", "Pizza Night (2024) [Multi-Sub]")
        shows("Blade Runner 2049", "Blade Runner 2049 [4K]")
    }

    @Test fun theYearInTheNameIsKeptAsData() {
        assertEquals(2024, VodTitles.year("Pizza Night [Multi-Subs] [2024]"))
        assertEquals(1999, VodTitles.year("Old Film (1999)"))
        assertEquals(null, VodTitles.year("Blade Runner 2049"))
    }

    @Test fun lostSwedishLettersComeBackFromTheVerifiedTitleOnly() {
        assertEquals("Snöstormen [SE] [2025]", VodTitles.withAccents("Snostormen [SE] [2025]", "Snöstormen"))
        assertEquals("SE| Hälsningar från Åre", VodTitles.withAccents("SE| Halsningar fran Are", "Hälsningar från Åre"))
        // A translated title is another title: the provider's name stays.
        assertEquals("Snowstorm [2025]", VodTitles.withAccents("Snowstorm [2025]", "Snöstormen"))
        assertEquals("Pizza Night", VodTitles.withAccents("Pizza Night", null))
    }
}
