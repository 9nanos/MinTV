package tv.own.owntv.features.live

import org.junit.Assert.*
import org.junit.Test

class SwedishChannelsTest {
    @Test fun varmlandAliasesRemainRegionalAcrossAdvertisedQualitiesAndCountryDecorations() {
        for (base in listOf("SVT1", "SVT2")) {
            val national = base.lowercase()
            for (name in listOf("$base Värmland HD", "SE | $base Varmland FHD", "$base Va\u0308rmland SD", "${base.replace("SVT", "SVT ")} VÄRMLAND 1080p")) {
                val recognized = SwedishChannels.recognize(name)!!
                assertEquals(national + "varmland", recognized.identity)
                assertEquals("$base Värmland", recognized.label)
                assertNotEquals(SwedishChannels.recognize(base)!!.identity, recognized.identity)
            }
            assertNull(SwedishChannels.recognize("$base Värmland Highlights"))
        }
    }
    private fun variant(id: Long, name: String, source: Long = 1, remote: String = "$id") =
        SwedishVariant(id, source, "$source:$remote", name, SwedishChannels.recognize(name)!!, id.toInt())
    @Test fun namingDecorationsDoNotChangeIdentity() {
        assertEquals(setOf("svt1"), listOf("SE | SVT1 HD", "SVT 1 FHD", "SVT1 Sverige").map { SwedishChannels.recognize(it)!!.identity }.toSet())
        assertEquals(setOf("tv4"), listOf("TV4 HD SE", "SE: TV4 FHD").map { SwedishChannels.recognize(it)!!.identity }.toSet())
    }
    @Test fun broadcasterNumbersAndSportsChannelsRemainDistinct() {
        val names = listOf("SVT1", "SVT2", "TV4", "TV4 Hockey FHD SE", "TV4 Sport Live 1", "TV4 Sport Live 2")
        assertEquals(names.size, names.map { SwedishChannels.recognize(it)!!.identity }.distinct().size)
        assertNull(SwedishChannels.recognize("SE | TV4 Play Hockey"))
    }
    @Test fun defaultOrderIsSwedishTelevisionRatherThanAlphabetical() {
        val names = listOf("TV12", "SVT2", "TV4", "SVT1", "Sjuan", "Kanal 5")
        assertEquals(listOf("SVT1", "SVT2", "TV4", "Kanal 5", "Sjuan", "TV12"), SwedishChannels.group(names.mapIndexed { i, n -> variant(i.toLong(), n) }).map { it.label })
    }
    @Test fun explicitUhdLabelsAreFilteredButVagueNamesAreNot() {
        for (label in listOf("4K", "UHD", "Ultra HD", "2160p", "3840x2160")) {
            val group = SwedishChannels.group(listOf(variant(1, "SE: TV4 $label"))).single()
            assertNull(group.preferred(null, false)); assertNotNull(group.preferred(null, true))
        }
        assertEquals(ChannelQuality.UNKNOWN, SwedishChannels.recognize("SE: TV4 Ultra")!!.quality)
    }
    @Test fun groupingKeepsAllOriginalSourcesAndExplicitChoiceWins() {
        val rows = listOf(variant(1, "TV4 SD"), variant(2, "TV4 HD"), variant(3, "TV4 FHD"), variant(4, "TV4 UHD", 2))
        val group = SwedishChannels.group(rows).single()
        assertEquals(4, group.variants.size)
        assertEquals(2L, group.preferred(null, false)!!.id)
        assertEquals(4L, group.preferred("2:4", false)!!.id)
        assertEquals(2, group.variants.map { it.sourceId }.distinct().size)
    }
    @Test fun regionsTimeshiftAndAudioAreNotMerged() {
        val rows = listOf("SE: SVT1 Stockholm HD", "SE: SVT1 Skåne HD", "SE: SVT1 +1 HD", "SE: SVT1 English HD", "SVT1 HD")
        assertEquals(5, SwedishChannels.group(rows.mapIndexed { i, n -> variant(i.toLong(), n) }).size)
        assertNull(SwedishChannels.recognize("NO | TV4 HD"))
        assertNull(SwedishChannels.recognize("Uncertain unnamed channel"))
    }
    @Test fun stableProviderChoiceSurvivesResyncAndMissingChoiceFallsBack() {
        val group = SwedishChannels.group(listOf(variant(900, "TV4 HD", remote = "same"), variant(901, "TV4 FHD"))).single()
        assertEquals(900L, group.preferred("1:same", false)!!.id)
        assertEquals(900L, group.preferred("removed:source", false)!!.id)
    }
    @Test fun automaticQualityIsHdThenSdThenFhdThenUnknownWithUhdOptInLast() {
        val rows = listOf(variant(1, "TV4 UHD"), variant(2, "TV4"), variant(3, "TV4 FHD"), variant(4, "TV4 SD"), variant(5, "TV4 HD"))
        for (removed in 0..4) {
            val remaining = rows.dropLast(removed)
            val group = SwedishChannels.group(remaining).single()
            assertEquals(5L - removed, group.preferred(null, true)!!.id)
            if (removed == 4) assertNull(group.preferred(null, false))
        }
        assertEquals(rows, SwedishChannels.group(rows).single().variants)
    }
    @Test fun everyExplicitVariantOverridesQualityAndVisibilityDefaults() {
        val rows = listOf("SD", "HD", "FHD", "UHD", "").mapIndexed { index, quality -> variant(index.toLong(), "TV4 $quality") }
        val group = SwedishChannels.group(rows).single()
        for (row in rows) assertEquals(row, group.preferred(row.stableKey, false))
        assertEquals(ChannelQuality.FHD, SwedishChannels.group(listOf(variant(1, "TV4 FHD"))).single().preferred(null, false)!!.name.quality)
    }
    @Test fun manualOrderAndHideOnlyChangeDerivedView() {
        val rows = listOf(variant(1, "SVT1"), variant(2, "SVT2"), variant(3, "TV4"))
        assertEquals(listOf("TV4", "SVT1"), SwedishChannels.group(rows, listOf("tv4"), setOf("svt2")).map { it.label })
        assertEquals(3, rows.size)
        assertEquals(3, SwedishChannels.group(rows).size)
    }
    @Test fun viaplaySportChannelsLandInSport() {
        for ((raw, label) in listOf("SE: Viaplay Sport 1 HD" to "V Sport 1", "Viaplay Vinter FHD" to "V Sport Vinter",
            "VIAPLAY SPORT PREMIUM" to "V Sport Premium", "Viaplay Hockey SE" to "V Sport Hockey")) {
            val name = SwedishChannels.recognize(raw)!!
            assertEquals(label, name.label)
            assertEquals(SwedishCollection.SPORT, name.collection)
        }
        assertNull(SwedishChannels.recognize("Viaplay Film"))
    }
    @Test fun channelsCarryingTheOwnersSportsAreRecognizedAsSport() {
        for ((raw, label) in listOf("SE: V Sport Golf HD" to "V Sport Golf", "V SPORT GOLF FHD" to "V Sport Golf",
            "Viaplay Sport HD SE" to "Viaplay Sport", "SE | Viaplay Sport" to "Viaplay Sport", "Viaplay Sport Golf FHD SE" to "V Sport Golf",
            "Viaplay Golf" to "V Sport Golf", "V Sport 1 Sverige HD SE" to "V Sport 1", "TV4 Sport Live 4 FHD" to "TV4 Sport Live 4", "SE: Eurosport 2" to "Eurosport 2")) {
            val name = SwedishChannels.recognize(raw)!!
            assertEquals(label, name.label)
            assertEquals(SwedishCollection.SPORT, name.collection)
            assertEquals(label != "V Sport 1", SwedishChannels.inSport(name))
        }
        assertNotEquals(SwedishChannels.recognize("Viaplay Sport")!!.identity, SwedishChannels.recognize("Viaplay Sport 1")!!.identity)
        // The same Viaplay channel under its old and new names is one card with several sources.
        assertEquals(1, SwedishChannels.group(listOf(variant(1, "V Sport Golf HD SE"), variant(2, "Viaplay Sport Golf FHD SE"))).size)
    }
    @Test fun generalChannelsWithTheOwnersSportsAlsoAppearInSport() {
        for (raw in listOf("SVT1 HD", "SVT2", "SVTB/SVT24 FHD SE", "TV4 FHD", "Kanal 5", "TV6", "TV10", "TV12 SD")) {
            val name = SwedishChannels.recognize(raw)!!
            assertEquals(SwedishCollection.GENERAL, name.collection)
            assertTrue(raw, SwedishChannels.inSport(name))
        }
        for (raw in listOf("TV3", "Sjuan", "Kanal 9", "SVT Barn", "SVT1 Värmland")) assertFalse(raw, SwedishChannels.inSport(SwedishChannels.recognize(raw)!!))
    }
    @Test fun juniorWorldChampionshipChannelsJoinSportWithoutOtherForeignChannels() {
        for ((raw, label) in listOf("TSN 1 HD CA" to "TSN 1", "TSN 4 HD CA" to "TSN 4", "CA: TSN5 FHD" to "TSN 5", "Expressen TV HD SE" to "Expressen TV")) {
            val name = SwedishChannels.recognize(raw)!!
            assertEquals(label, name.label)
            assertEquals(SwedishCollection.SPORT, name.collection)
        }
        assertEquals(ChannelQuality.HD, SwedishChannels.recognize("TSN 2 HD CA")!!.quality)
        for (raw in listOf("RDS HD CA", "CA: CBC HD", "Sportsnet One HD CA", "US: TSN 1", "TSN 6 HD CA")) assertNull(raw, SwedishChannels.recognize(raw))
        assertNotEquals(SwedishCollection.SPORT, SwedishChannels.recognize("SE: EXPRESSEN PPV 1")?.collection)
    }
    @Test fun hockeyAndSportListsOnlyTheOwnersSportsAndOtherSportChannelsMoveToOther() {
        for (raw in listOf("TV4 Hockey FHD SE", "TV4 Sport Live 3 HD SE", "TV4 Sportkanalen HD SE", "V Sport Golf HD SE", "Viaplay Sport HD SE",
            "V Sport Extra FHD SE", "V Sport Vinter HD SE", "Eurosport 2 HD SE", "Expressen TV HD SE", "TSN 4 HD CA")) {
            val name = SwedishChannels.recognize(raw)!!
            assertEquals(raw, SwedishCollection.SPORT, SwedishChannels.tab(name))
        }
        for (raw in listOf("TV4 Fotboll FHD SE", "TV4 Tennis HD SE", "V Sport 1 Sverige HD SE", "V Sport Premium FHD SE", "V Sport Motor HD SE",
            "V Sport Fotboll HD SE", "Viaplay Sport 2", "Eurosport 1 HD SE", "SE: Hockeyettan")) {
            val name = SwedishChannels.recognize(raw) ?: continue
            assertEquals(raw, SwedishCollection.OTHER, SwedishChannels.tab(name))
            assertFalse(raw, SwedishChannels.inSport(name))
        }
        // General channels keep their own tab and are also listed in Hockey & sport.
        assertEquals(SwedishCollection.GENERAL, SwedishChannels.tab(SwedishChannels.recognize("TV4 HD SE")!!))
        assertEquals(SwedishCollection.OTHER, SwedishChannels.tab(SwedishChannels.recognize("CNN")!!))
    }
    @Test fun subtitleTagsAreTheSameChannel() {
        val names = listOf("SE: Animal Planet FHD", "SE: Animal Planet [Multi-sub]", "SE: Animal Planet (Multi-Subs) HD")
        assertEquals(setOf("animalplanet"), names.map { SwedishChannels.recognize(it)!!.identity }.toSet())
        assertEquals("Animal Planet", SwedishChannels.recognize("SE: Animal Planet [Multi-sub]")!!.label)
        assertEquals(1, SwedishChannels.group(names.mapIndexed { i, n -> variant(i.toLong(), n) }).size)
    }
}
