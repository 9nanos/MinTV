package tv.own.owntv.features.series

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewEpisodesPlaceholderRuleTest {
    @Test fun loadingWithContentLastTimeShowsPlaceholder() {
        assertTrue(NewEpisodesPlaceholderRule.show(hadContent = true, loading = true))
    }

    @Test fun loadingWithEmptyRowLastTimeShowsNothing() {
        assertFalse(NewEpisodesPlaceholderRule.show(hadContent = false, loading = true))
    }

    @Test fun firstTimeOrUnknownShowsNothing() {
        assertFalse(NewEpisodesPlaceholderRule.show(hadContent = null, loading = true))
    }

    @Test fun loadedNeverShowsPlaceholder() {
        assertFalse(NewEpisodesPlaceholderRule.show(hadContent = true, loading = false))
        assertFalse(NewEpisodesPlaceholderRule.show(hadContent = false, loading = false))
        assertFalse(NewEpisodesPlaceholderRule.show(hadContent = null, loading = false))
    }
}
