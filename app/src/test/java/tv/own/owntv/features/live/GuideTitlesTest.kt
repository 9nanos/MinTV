package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Test

class GuideTitlesTest {
    @Test fun theProvidersLiveMarkIsNotShown() {
        assertEquals("SHL : Rögle - Färjestad", GuideTitles.display("SHL : Rögle - Färjestad ᴸᶦᵛᵉ"))
        assertEquals("SHL : Djurgården - HV71 SHL", GuideTitles.display("SHL : Djurgården - HV71 SHL ᴸᶦᵛᵉ"))
        assertEquals("Rapport", GuideTitles.display("Rapport"))
        assertEquals("Ishockey: Luleå – Skellefteå", GuideTitles.display("Ishockey: Luleå – Skellefteå"))
    }
}
