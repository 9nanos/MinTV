package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Test

class RevealCollectionTest {
    @Test fun newsAndChildrenAreListedUnderOther() {
        assertEquals(SwedishCollection.OTHER, revealCollection(SwedishCollection.NEWS))
        assertEquals(SwedishCollection.OTHER, revealCollection(SwedishCollection.CHILDREN))
    }

    @Test fun generalAndSportKeepTheirOwnTab() {
        assertEquals(SwedishCollection.GENERAL, revealCollection(SwedishCollection.GENERAL))
        assertEquals(SwedishCollection.SPORT, revealCollection(SwedishCollection.SPORT))
    }
}
