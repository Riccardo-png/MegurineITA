package moe.megurine.music.ui.player

import moe.megurine.music.music.lyrics.LyricLine
import moe.megurine.music.music.lyrics.LyricWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricCountdownTest {
    private fun line(startMs: Long, endMs: Long? = null): LyricLine = LyricLine(
        timeMs = startMs,
        text = "line",
        words = endMs?.let { listOf(LyricWord(startMs, it, "line")) }.orEmpty(),
    )

    @Test
    fun buildsIntroAndInterludeForLongGaps() {
        val lines = listOf(
            line(6_000L, 10_000L),
            line(16_000L, 18_000L),
            line(25_000L, 26_000L),
        )
        val interludes = buildLyricInterludes(lines)
        assertEquals(
            listOf(
                LyricInterlude(nextIndex = 0, startMs = 0L, endMs = 6_000L),
                LyricInterlude(nextIndex = 1, startMs = 10_000L, endMs = 16_000L),
                LyricInterlude(nextIndex = 2, startMs = 18_000L, endMs = 25_000L),
            ),
            interludes,
        )
        assertNull(lyricInterludeAt(interludes, 9_999L))
        assertEquals(interludes[0], lyricInterludeAt(interludes, 0L))
        assertEquals(interludes[1], lyricInterludeAt(interludes, 12_000L))
        assertNull(lyricInterludeAt(interludes, 16_000L))
    }

    @Test
    fun overlappingLineEndsSuppressInterlude() {
        val lines = listOf(
            line(1_000L, 9_000L),
            line(5_000L, 9_500L),
            line(11_000L, 12_000L),
        )
        val interludes = buildLyricInterludes(lines)
        assertTrue(interludes.isEmpty())
    }

    @Test
    fun waitingVisibilityAndRevealTimeline() {
        val wait = LyricInterlude(nextIndex = 1, startMs = 9_000L, endMs = 16_000L)
        assertEquals(0f, wait.visibility(9_349f))
        assertEquals(0f, wait.visibility(9_350f))
        assertTrue(wait.visibility(9_351f) > 0f)
        assertEquals(1f, wait.visibility(9_600f))
        assertEquals(1f, wait.visibility(15_750f))
        assertEquals(0f, wait.visibility(16_000f))
        assertEquals(0f, wait.revealProgress(9_600f))
        assertEquals(0.5f, wait.revealProgress(12_675f), 0.001f)
        assertEquals(1f, wait.revealProgress(15_750f))
    }

    @Test
    fun waitingDistancesTreatBothNeighborsAsUnfocused() {
        assertEquals(1, lyricWaitingDistance(0, 1))
        assertEquals(1, lyricWaitingDistance(1, 1))
        assertEquals(2, lyricWaitingDistance(2, 1))
        assertEquals(2, lyricWaitingDistance(0, 2))
    }
}
