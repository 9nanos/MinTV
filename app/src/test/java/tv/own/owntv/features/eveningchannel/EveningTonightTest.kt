package tv.own.owntv.features.eveningchannel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class EveningTonightTest {
    private val zone = ZoneId.of("Europe/Stockholm")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) = LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()
    private fun films(range: LongRange) = range.map { EveningFilm(it, "f$it", null) }

    /** Newest first, ids 1000 downwards. */
    private val recent = films(971L..1000L).reversed()

    @Test fun littleHistoryGivesTheNewestAdditions() {
        val signals = listOf(TasteSignal(5, 1, EveningTonight.FAVORITE), TasteSignal(6, 1, EveningTonight.WATCHED))
        assertFalse(EveningTonight.enoughHistory(signals))
        val picked = EveningTonight.pick(EveningTonight.taste(signals), mapOf(1L to films(1L..50L)), recent, emptySet(), personal = false, seed = 1)
        assertEquals(recent.take(EveningTonight.FILMS), picked)
        assertEquals(recent, EveningTonight.pick(emptyMap(), emptyMap(), recent, emptySet(), personal = false, seed = 9))
    }

    @Test fun seenAndStartedFilmsAreLeftOut() {
        val excluded = setOf(1000L, 999L, 3L)
        val picked = EveningTonight.pick(mapOf(1L to 5), mapOf(1L to films(1L..10L)), recent, excluded, personal = true, seed = 4)
        assertTrue(picked.none { it.id in excluded })
        assertEquals(EveningTonight.FILMS, picked.size)
    }

    @Test fun aTinyLibraryStillGetsAChannel() {
        val tiny = films(1L..2L)
        val picked = EveningTonight.pick(emptyMap(), emptyMap(), tiny, excluded = setOf(1L, 2L), personal = false, seed = 1)
        assertEquals(setOf(1L, 2L), picked.map { it.id }.toSet())
    }

    @Test fun theFavoritesCategoryComesFirstAndGetsTheBiggestShare() {
        val signals = listOf(
            TasteSignal(1, 10, EveningTonight.WATCHED), TasteSignal(2, 10, EveningTonight.WATCHED),
            TasteSignal(3, 20, EveningTonight.FAVORITE), TasteSignal(4, 20, EveningTonight.FAVORITE),
            // The same film watched and made a favorite counts once, as a favorite.
            TasteSignal(3, 20, EveningTonight.WATCHED),
        )
        assertTrue(EveningTonight.enoughHistory(signals))
        val taste = EveningTonight.taste(signals)
        assertEquals(mapOf(10L to 2, 20L to 6), taste)
        assertEquals(listOf(20L, 10L), EveningTonight.topCategories(taste))
        val horror = films(100L..159L); val drama = films(200L..259L)
        val picked = EveningTonight.pick(taste, mapOf(20L to horror, 10L to drama), recent, emptySet(), personal = true, seed = 7)
        val fromFavorite = picked.count { it.id in 100L..159L }
        val fromWatched = picked.count { it.id in 200L..259L }
        assertTrue(picked.first().id in 100L..159L)
        assertTrue("$fromFavorite vs $fromWatched", fromFavorite > fromWatched && fromWatched > 0)
        assertEquals(EveningTonight.FILMS, picked.size)
    }

    @Test fun forbiddenCategoriesDoNotShapeTheTaste() {
        val signals = listOf(TasteSignal(1, 66, EveningTonight.FAVORITE), TasteSignal(2, 7, EveningTonight.WATCHED), TasteSignal(3, null, EveningTonight.WATCHED))
        assertEquals(mapOf(7L to 1), EveningTonight.taste(signals, forbidden = setOf(66L)))
    }

    @Test fun samePickOnTheSameDayAndANewOneTheNextDay() {
        val taste = mapOf(1L to 3, 2L to 1)
        val pool = mapOf(1L to films(1L..60L), 2L to films(100L..160L))
        val day = EveningTonight.dayOf(at(2026, 12, 22, 20), zone)
        val a = EveningTonight.pick(taste, pool, recent, emptySet(), true, EveningTonight.seedFor(4, day))
        // Same day, candidates read in another order: the very same films in the very same order.
        val b = EveningTonight.pick(taste, pool.mapValues { it.value.reversed() }, recent, emptySet(), true, EveningTonight.seedFor(4, day))
        assertEquals(a, b)
        assertEquals(a, EveningTonight.pick(taste, pool, recent, emptySet(), true, EveningTonight.seedFor(4, EveningTonight.dayOf(at(2026, 12, 23, 2), zone))))
        val next = EveningTonight.pick(taste, pool, recent, emptySet(), true, EveningTonight.seedFor(4, day + 1))
        assertNotEquals(a.map { it.id }.toSet(), next.map { it.id }.toSet())
        assertNotEquals(EveningTonight.seedFor(4, day), EveningTonight.seedFor(5, day))
    }

    @Test fun theFrozenPickIsUsedOnlyOnItsOwnDay() {
        val stored = TonightPick(day = 20_000, seed = -42, keys = listOf("3:abc", "3:Film: the sequel", "12:x"))
        val decoded = EveningTonight.decode(EveningTonight.encode(stored))
        assertEquals(stored, decoded)
        assertEquals(stored.keys, EveningTonight.frozenFor(decoded, 20_000))
        assertNull(EveningTonight.frozenFor(decoded, 20_001))
        assertNull(EveningTonight.frozenFor(null, 20_000))
        assertNull(EveningTonight.decode("garbage"))
        assertNull(EveningTonight.decode(null))
        assertEquals(3L to "Film: the sequel", EveningTonight.splitKey("3:Film: the sequel"))
        assertNull(EveningTonight.splitKey("nope"))
        assertEquals("3:Name", EveningTonight.keyOf(3, null, "Name"))
        assertEquals("3:r1", EveningTonight.keyOf(3, "r1", "Name"))
    }

    @Test fun aPickKeepsItsReasonsAndOldPicksStillRead() {
        val stored = TonightPick(day = 20_000, seed = 7, keys = listOf("3:a", "3:b"), reasons = listOf(11L, 12L))
        assertEquals(stored, EveningTonight.decode(EveningTonight.encode(stored)))
        // Stored before part 9: three fields, no reasons.
        assertEquals(TonightPick(20_000, 7, listOf("3:a", "3:b")), EveningTonight.decode("20000\u001F7\u001F3:a\u001E3:b"))
    }

    @Test fun onlyFilmsFromTheTastesCategoriesGetABecauseLine() {
        val films = listOf(EveningFilm(1, "a", null, categoryId = 11), EveningFilm(2, "b", null, categoryId = 99), EveningFilm(3, "c", null))
        val shown = EveningTonight.withReasons(films, listOf(11L), mapOf(11L to "SE | Skräck", 99L to "Drama"))
        assertEquals(listOf("Skräck", null, null), shown.map { it.reason })
        assertEquals(films, EveningTonight.withReasons(films, emptyList(), mapOf(11L to "Skräck")))
    }

    @Test fun theEveningDayTurnsAtFiveInTheMorning() {
        val evening = EveningTonight.dayOf(at(2026, 12, 22, 21), zone)
        assertEquals(evening, EveningTonight.dayOf(at(2026, 12, 23, 0, 30), zone))
        assertEquals(evening, EveningTonight.dayOf(at(2026, 12, 23, 4, 59), zone))
        assertEquals(evening + 1, EveningTonight.dayOf(at(2026, 12, 23, 5, 0), zone))
        assertEquals(evening, EveningTonight.dayOf(at(2026, 12, 22, 5, 0), zone))
        assertEquals(evening - 1, EveningTonight.dayOf(at(2026, 12, 22, 4, 59), zone))
    }
}
