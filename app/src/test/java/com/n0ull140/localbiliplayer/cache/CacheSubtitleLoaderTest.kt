package com.n0ull140.localbiliplayer.cache

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class CacheSubtitleLoaderTest {

    @Test
    fun skipsUnreadableOrMalformedFilesWithoutDroppingOtherTracks() {
        val files = listOf(
            "doc_io" to "1.subtitle",
            "doc_sec" to "2.subtitle",
            "doc_arg" to "3.subtitle",
            "doc_null" to "4.subtitle",
            "doc_bad_json" to "5.subtitle",
            "doc_zh_ai" to "6.subtitle",
            "doc_human" to "7.subtitle",
        )
        val validAi = """{"type": "AIsubtitle", "lang": "zh", "body": [{"from": 0, "to": 1, "content": "AI 字幕"}]}"""
        val validHuman = """{"body": [{"from": 0, "to": 1, "content": "人工字幕"}]}"""

        val tracks = loadSubtitleTracks(files) { docId ->
            when (docId) {
                "doc_io" -> throw IOException("broken")
                "doc_sec" -> throw SecurityException("denied")
                "doc_arg" -> throw IllegalArgumentException("bad uri")
                "doc_null" -> null
                "doc_bad_json" -> "{broken"
                "doc_zh_ai" -> validAi
                "doc_human" -> validHuman
                else -> null
            }
        }

        assertEquals(listOf("7.subtitle", "6.subtitle"), tracks.map { it.id })
        assertEquals(listOf("字幕", "中文（AI）"), tracks.map { it.label })
    }
}
