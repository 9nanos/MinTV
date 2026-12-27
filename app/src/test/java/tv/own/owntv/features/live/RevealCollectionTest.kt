package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Test

class RevealCollectionTest {
    private fun tab(raw: String) = revealCollection(SwedishChannels.recognize(raw)!!)

    @Test fun newsChildrenAndOtherSportChannelsAreListedUnderOther() {
        assertEquals(SwedishCollection.OTHER, tab("CNN"))
        assertEquals(SwedishCollection.OTHER, tab("Nickelodeon"))
        assertEquals(SwedishCollection.OTHER, tab("TV4 Fotboll"))
    }

    @Test fun generalAndTheOwnersSportChannelsKeepTheirOwnTab() {
        assertEquals(SwedishCollection.GENERAL, tab("SVT1"))
        assertEquals(SwedishCollection.SPORT, tab("TV4 Hockey"))
    }
}
