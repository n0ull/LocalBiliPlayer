package app.n0ull140.localbiliplayer.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryJsonParserTest {

    @Test
    fun hasDrmDetectsNonEmptyDrmFieldsAndIgnoresNullEmptyOrMalformedInputs() {
        assertTrue(
            EntryJsonParser.hasDrm("""{"video":[{"widevinePssh":"AAAA"}]}"""),
        )
        assertTrue(
            EntryJsonParser.hasDrm("""{"video":[{"bilidrmUri":"bili://drm/1"}]}"""),
        )
        assertFalse(
            EntryJsonParser.hasDrm("""{"video":[{"widevinePssh":null,"bilidrmUri":null}]}"""),
        )
        assertFalse(
            EntryJsonParser.hasDrm("""{"video":[{"widevinePssh":"","bilidrmUri":""}]}"""),
        )
        assertFalse(EntryJsonParser.hasDrm("""{"video":[]}"""))
        assertFalse(EntryJsonParser.hasDrm("""{"video":{}}"""))
        assertFalse(EntryJsonParser.hasDrm("""{}"""))
        assertFalse(EntryJsonParser.hasDrm("{broken-json"))
    }

    @Test
    fun parseEntryReadsFieldsPreservesLargeTimestampAndIgnoresNullStrings() {
        val fullJson =
            """
            {
              "title": "全流程攻略",
              "owner_name": "作者",
              "total_time_milli": 8410517,
              "quality_pithy_description": "1080P",
              "time_create_stamp": 1792820839973,
              "page_data": {
                "width": 1920,
                "height": 1080,
                "page": 16,
                "part": "  【附录】影院  "
              }
            }
            """.trimIndent()
        val full = EntryJsonParser.parseEntry(fullJson)
        assertNotNull(full)
        assertEquals(
            EntryJsonParser.EntryMeta(
                title = "全流程攻略",
                ownerName = "作者",
                durationMs = 8_410_517L,
                qualityLabel = "1080P",
                width = 1920,
                height = 1080,
                pageIndex = 16,
                timeCreateStamp = 1_792_820_839_973L,
                partTitle = "【附录】影院",
            ),
            full,
        )

        val nullableJson =
            """
            {
              "title": null,
              "owner_name": null,
              "quality_pithy_description": null,
              "page_data": {"page": 2, "part": null}
            }
            """.trimIndent()
        val nullable = EntryJsonParser.parseEntry(nullableJson)!!
        assertEquals("", nullable.title)
        assertEquals("", nullable.ownerName)
        assertEquals("", nullable.qualityLabel)
        assertEquals(2, nullable.pageIndex)
        assertEquals("", nullable.partTitle)

        val minimal = EntryJsonParser.parseEntry("""{"title": "单P"}""")!!
        assertEquals("单P", minimal.title)
        assertEquals(1, minimal.pageIndex)
        assertEquals(0, minimal.width)
        assertEquals(0, minimal.height)

        val omittedPart = EntryJsonParser.parseEntry("""{"title": "主标题", "page_data": {"page": 2}}""")!!
        assertEquals(2, omittedPart.pageIndex)
        assertEquals("", omittedPart.partTitle)

        assertNull(EntryJsonParser.parseEntry("{not-json"))
        assertNull(EntryJsonParser.parseEntry("[1, 2, 3]"))
    }
}
