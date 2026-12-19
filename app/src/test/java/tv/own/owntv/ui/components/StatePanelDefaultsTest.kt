package tv.own.owntv.ui.components

import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.home.TvType

/** The shared state panel stays on the type scale in docs/design/riktlinjer.md (nothing under 18 mpx). */
class StatePanelDefaultsTest {
    private val scale = setOf(TvType.Label, TvType.Meta, TvType.Body, TvType.Title, TvType.Headline)

    @Test
    fun sizesComeFromTheTypeScale() {
        listOf(StatePanelDefaults.TitleSize, StatePanelDefaults.BodySize, StatePanelDefaults.MetaSize, StatePanelDefaults.ButtonSize)
            .forEach { assertTrue("$it is not on the scale", it in scale && it >= 18) }
    }

    @Test
    fun titleOutranksBodyAndBodyOutranksMeta() {
        assertTrue(StatePanelDefaults.TitleSize > StatePanelDefaults.BodySize)
        assertTrue(StatePanelDefaults.BodySize > StatePanelDefaults.MetaSize)
    }
}
