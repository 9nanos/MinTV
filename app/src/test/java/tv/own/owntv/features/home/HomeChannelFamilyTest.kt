package tv.own.owntv.features.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HomeChannelFamilyTest {
    @Test fun regionalAndEpgVariantsShareOneHomeCard() {
        assertEquals("svt1", homeChannelFamily("svt1"))
        assertEquals("svt1", homeChannelFamily("svt1varmland"))
        assertEquals("svt1", homeChannelFamily("svt1:svt1.regional.se"))
        assertEquals("svt2", homeChannelFamily("svt2varmland"))
    }
    @Test fun distinctBroadcastersStayDistinct() {
        assertNotEquals(homeChannelFamily("svt1"), homeChannelFamily("svt2"))
        assertNotEquals(homeChannelFamily("tv4"), homeChannelFamily("tv4hockey"))
        assertNotEquals(homeChannelFamily("tv4sportlive1"), homeChannelFamily("tv4sportlive2"))
    }
}
