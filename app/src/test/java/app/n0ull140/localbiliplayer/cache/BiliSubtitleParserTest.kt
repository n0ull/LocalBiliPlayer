package app.n0ull140.localbiliplayer.cache

import app.n0ull140.localbiliplayer.model.SubtitleCue
import app.n0ull140.localbiliplayer.model.SubtitleTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class BiliSubtitleParserTest {

    @Test
    fun parsesAiChineseSubtitleWithMetadataAndDecimalTimes() {
        val json =
            """
            {
              "font_size": 0.4,
              "type": "AIsubtitle",
              "lang": "zh",
              "version": "v1.7.0.4",
              "body": [
                {"from": 1.5, "to": 3.25, "content": "  第二句  "},
                {"from": 0.68, "to": 1.5, "content": "第一句"}
              ]
            }
            """.trimIndent()

        val track = BiliSubtitleParser.parse("1.subtitle", json)
        assertNotNull(track)
        track!!
        assertEquals("zh", track.languageCode)
        assertTrue(track.isAi)
        assertEquals("中文（AI）", track.label)
        assertEquals(
            listOf(
                SubtitleCue(680L, 1500L, "第一句"),
                SubtitleCue(1500L, 3250L, "第二句"),
            ),
            track.cues,
        )
    }

    @Test
    fun parsesEscapedQuotesUnicodeAndBackslashes() {
        val json =
            """
            {
              "type": "AIsubtitle",
              "lang": "en",
              "body": [
                {"from": 1.28, "to": 2, "content": "Like \"Knights of Valour\" \\ test\nline \u4E2D"}
              ]
            }
            """.trimIndent()

        val track = BiliSubtitleParser.parse("en.subtitle", json)!!
        assertEquals("英语（AI）", track.label)
        assertEquals(
            listOf(SubtitleCue(1280L, 2000L, "Like \"Knights of Valour\" \\ test\nline 中")),
            track.cues,
        )
    }

    @Test
    fun parsesHumanSubtitleWithoutLangAndPreservesOverlappingCues() {
        val json =
            """
            {"body":[
              {"from":0,"to":1.667,"location":0,"content":"第一行"},
              {"from":1.034,"to":2.726,"location":0,"content":"重叠第二行"}
            ]}
            """.trimIndent()

        val track = BiliSubtitleParser.parse("human.subtitle", json)!!
        assertNull(track.languageCode)
        assertFalse(track.isAi)
        assertEquals("字幕", track.label)
        assertEquals(
            listOf(
                SubtitleCue(0L, 1667L, "第一行"),
                SubtitleCue(1034L, 2726L, "重叠第二行"),
            ),
            track.cues,
        )
    }

    @Test
    fun filtersInvalidCuesAndRejectsEmptyOrMalformedJson() {
        assertNull(BiliSubtitleParser.parse("bad.subtitle", "{not-json"))
        assertNull(BiliSubtitleParser.parse("empty.subtitle", """{"body": []}"""))

        val json =
            """
            {
              "lang": "ja",
              "body": [
                {"from": 2.0, "to": 2.0, "content": "zero duration"},
                {"from": 5.0, "to": 3.0, "content": "reversed"},
                {"from": 0.0, "to": 1.0, "content": "   "},
                {"from": 1.0, "to": 2.5, "content": "こんにちは"}
              ]
            }
            """.trimIndent()
        val track = BiliSubtitleParser.parse("ja.subtitle", json)!!
        assertEquals("日语", track.label)
        assertEquals(listOf(SubtitleCue(1000L, 2500L, "こんにちは")), track.cues)
    }

    @Test
    fun sortAndLabelOrdersHumanFirstAndDisambiguatesDuplicateLabels() {
        val dummyCue = listOf(SubtitleCue(0L, 1000L, "x"))
        val tracks = listOf(
            SubtitleTrack("ja_ai", "ja", isAi = true, label = "日语（AI）", cues = dummyCue),
            SubtitleTrack("en_ai", "en", isAi = true, label = "英语（AI）", cues = dummyCue),
            SubtitleTrack("zh_ai", "zh", isAi = true, label = "中文（AI）", cues = dummyCue),
            SubtitleTrack("h2", null, isAi = false, label = "字幕", cues = dummyCue),
            SubtitleTrack("h1", null, isAi = false, label = "字幕", cues = dummyCue),
            SubtitleTrack("zh_human", "zh", isAi = false, label = "中文", cues = dummyCue),
        )

        val sorted = BiliSubtitleParser.sortAndLabelTracks(tracks)
        assertEquals(
            listOf("zh_human", "h1", "h2", "zh_ai", "en_ai", "ja_ai"),
            sorted.map { it.id },
        )
        assertEquals(
            listOf("中文", "字幕 1", "字幕 2", "中文（AI）", "英语（AI）", "日语（AI）"),
            sorted.map { it.label },
        )
    }

    @Test
    fun resolvesLocaleFallbackAndFallsBackToRawCodeWhenUnknown() {
        fun labelFor(lang: String, ai: Boolean = false): String {
            val typePart = if (ai) "\"type\": \"AIsubtitle\", " else ""
            val json = """{$typePart"lang": "$lang", "body": [{"from": 0, "to": 1, "content": "hi"}]}"""
            return BiliSubtitleParser.parse("$lang.subtitle", json)!!.label
        }

        assertEquals("韩语", labelFor("ko"))
        assertEquals("韩语（AI）", labelFor("ko", ai = true))
        assertEquals("繁体中文", labelFor("zh-TW"))
        assertEquals("繁体中文", labelFor("zh_TW"))
        assertEquals("繁体中文", labelFor("zh-Hant-TW"))
        assertEquals("中文", labelFor("zh-SG"))

        for (code in listOf("ab", "af", "ka")) {
            val expected = Locale.forLanguageTag(code).getDisplayLanguage(Locale.SIMPLIFIED_CHINESE).trim()
            assertTrue("Expected localized name for $code", expected.isNotEmpty())
            assertNotEquals(code, expected)
            assertEquals(expected, labelFor(code))
        }
        val abExpected = Locale.forLanguageTag("ab").getDisplayLanguage(Locale.SIMPLIFIED_CHINESE).trim()
        assertEquals("$abExpected（AI）", labelFor("ab", ai = true))

        assertEquals("xx", labelFor("xx"))
        assertEquals("123", labelFor("123"))
        assertEquals("ai-zh", labelFor("ai-zh"))
    }

    @Test
    fun rejectsSignedUnicodeEscapesExcessiveNestingAndDecodesSurrogatePairs() {
        val surrogateJson = """{"lang": "en", "body": [{"from": 0, "to": 1, "content": "\uD83D\uDE00"}]}"""
        val surrogateTrack = BiliSubtitleParser.parse("emoji.subtitle", surrogateJson)!!
        assertEquals(listOf(SubtitleCue(0L, 1000L, "😀")), surrogateTrack.cues)

        val plusEscape = """{"body": [{"from": 0, "to": 1, "content": "\u+041"}]}"""
        val minusEscape = """{"body": [{"from": 0, "to": 1, "content": "\u-001"}]}"""
        assertNull(BiliSubtitleParser.parse("plus.subtitle", plusEscape))
        assertNull(BiliSubtitleParser.parse("minus.subtitle", minusEscape))

        val deepArray = "[".repeat(40) + "0" + "]".repeat(40)
        val deepObject = """{"a": """.repeat(40) + "1" + "}".repeat(40)
        assertNull(BiliSubtitleParser.parse("deep_arr.subtitle", deepArray))
        assertNull(BiliSubtitleParser.parse("deep_obj.subtitle", deepObject))
    }
}
