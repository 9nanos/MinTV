package tv.own.owntv.features.metadata

import org.junit.Assert.assertEquals
import org.junit.Test

class MetadataStringsTest {
    @Test fun readsNamesInOrder() =
        assertEquals(listOf("Drama", "Thriller"), MetadataStrings.list("""["Drama","Thriller"]"""))

    @Test fun missingBlankOrBrokenGivesEmpty() {
        assertEquals(emptyList<String>(), MetadataStrings.list(null))
        assertEquals(emptyList<String>(), MetadataStrings.list("  "))
        assertEquals(emptyList<String>(), MetadataStrings.list("""["Drama","""))
        assertEquals(emptyList<String>(), MetadataStrings.list("""{"genres":["Drama"]}"""))
    }

    @Test fun oddEntryIsSkippedNotTheWholeList() =
        assertEquals(listOf("Drama", "Komedi"),
            MetadataStrings.list("""["Drama", null, 18, {"name":"x"}, "", "  ", " Komedi "]"""))
}
