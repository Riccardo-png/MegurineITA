package moe.megurine.music.music.lyrics

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricoLyricsTest {
    @Test
    fun structuredApi5BuildsWordsTranslationAndRomanization() {
        val payload = JSONObject(
            """
            {
              "type": "structured",
              "tags": {"ti": "晴天", "ar": "周杰伦", "al": "叶惠美", "date": "2003"},
              "original": [
                [0, 2000, [[0, 500, "故"], [500, 1000, "事"], [1000, 2000, "的小黄花"]]],
                [2000, 4000, "从出生那年就飘着"]
              ],
              "translated": [
                [0, 2000, "The little yellow flower of the story"],
                [2000, 4000, [[2000, 3000, "Since"], [3000, 4000, "birth"]]]
              ],
              "romanization": [
                [0, 2000, [[0, 500, "gu"], [500, 1000, "shi"]]]
              ]
            }
            """.trimIndent(),
        )
        val result = LyricoLyrics.toResult(payload)
        assertNotNull(result)
        assertTrue(result!!.lyric.startsWith("[00:00.000]<00:00.000>故<00:00.500>事<00:01.000>的小黄花"))
        assertTrue(result.lyric.contains("[00:02.000]从出生那年就飘着"))
        assertTrue(result.translation.contains("[00:00.000]The little yellow flower of the story"))
        assertTrue(result.translation.contains("[00:02.000]<00:02.000>Since<00:03.000>birth"))
        assertTrue(result.roman.contains("<00:00.000>gu<00:00.500>shi"))

        val lines = buildLyrics(result.lyric, result.translation, result.roman, true, true)
        assertEquals(2, lines.size)
        assertEquals("故事的小黄花", lines[0].text)
        assertEquals(3, lines[0].words.size)
        assertEquals(0L, lines[0].words[0].startTimeMs)
        assertEquals(500L, lines[0].words[0].endTimeMs)
        assertEquals(2000L, lines[0].words[2].endTimeMs)
        assertEquals("The little yellow flower of the story", lines[0].translation)
        assertEquals("gushi", lines[0].roman)
        assertEquals("从出生那年就飘着", lines[1].text)
        assertEquals("Sincebirth", lines[1].translation)
        assertTrue(lines[1].words.isEmpty())
    }

    @Test
    fun sharedWordStartsMergeIntoSmoothWordTiming() {
        val payload = JSONObject(
            """
            {
              "type": "structured",
              "original": [
                [1000, 2500, [[1000, 1500, "你"], [1000, 1500, "好"], [1500, 2500, "呀"]]]
              ]
            }
            """.trimIndent(),
        )
        val result = LyricoLyrics.toResult(payload)
        assertNotNull(result)
        assertEquals("[00:01.000]<00:01.000>你<00:01.000>好<00:01.500>呀\n", result!!.lyric)
        val lines = buildLyrics(result.lyric, null, null, true, true)
        assertEquals(1, lines.size)
        assertEquals("你好呀", lines[0].text)
        assertEquals(2, lines[0].words.size)
        assertEquals(LyricWord(1000L, 1500L, "你好", false), lines[0].words[0])
        assertEquals(LyricWord(1500L, 6000L, "呀", false), lines[0].words[1])
    }

    @Test
    fun wordTimelineMatchesAbsoluteTimestamp() {
        val payload = JSONObject(
            """
            {
              "type": "structured",
              "original": [
                [12000, 16500, [[12000, 13000, "第一"], [13000, 14500, "句"], [14500, 16500, "歌词"]]],
                [18000, 21000, "下一句"]
              ]
            }
            """.trimIndent(),
        )
        val result = LyricoLyrics.toResult(payload)!!
        val lines = buildLyrics(result.lyric, null, null, true, true)
        assertEquals(2, lines.size)
        assertEquals(3, lines[0].words.size)
        assertEquals(LyricWord(12000L, 13000L, "第一", false), lines[0].words[0])
        assertEquals(LyricWord(13000L, 14500L, "句", false), lines[0].words[1])
        assertEquals(LyricWord(14500L, 18000L, "歌词", false), lines[0].words[2])
    }

    @Test
    fun api5RawTypesAreSupported() {
        for (type in listOf("rawPlainLrc", "rawVerbatimLrc", "rawEnhancedLrc", "rawMultiPersonEnhancedLrc", "rawTtml")) {
            val text = "[$type]content"
            assertEquals(text, LyricoLyrics.toResult(JSONObject().put("type", type).put(type, text))!!.lyric)
        }
        assertNull(LyricoLyrics.toResult(JSONObject().put("notFound", true)))
        assertNull(LyricoLyrics.toResult(JSONObject().put("type", "structured").put("original", JSONArray())))
        assertNull(LyricoLyrics.toResult(JSONObject().put("type", "rawTtml").put("rawTtml", "")))
        assertNull(LyricoLyrics.toResult(JSONObject().put("type", "raw_plain_lrc").put("lrc", "[00:01.00]旧")))
    }
}
