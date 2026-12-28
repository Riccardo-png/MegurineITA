package moe.megurine.music.ui.player

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.megurine.music.music.lyrics.LYRIC_INTERLUDE_THRESHOLD_MS
import moe.megurine.music.music.lyrics.LyricLine

private const val WaitingContentDurationMs = 400f
private const val WaitingContentPhaseMs = 250f
private const val WaitingContentEnterDelayMs = 150f
private const val WaitingEnterDelayMs = 350f
private const val WaitingEnterEndMs = 600f
private const val WaitingExtraEnterDelayMs =
    WaitingEnterDelayMs - WaitingContentEnterDelayMs
private const val WaitingMinScale = 0.92f
private const val WaitingInactiveAlpha = 0.4f

internal data class LyricInterlude(
    val nextIndex: Int,
    val startMs: Long,
    val endMs: Long,
) {
    fun visibility(timeMs: Float): Float {
        val enterTime = (timeMs - startMs - WaitingExtraEnterDelayMs)
            .coerceIn(0f, WaitingContentDurationMs)
        val enterProgress = ((enterTime - WaitingContentEnterDelayMs) / WaitingContentPhaseMs)
            .coerceIn(0f, 1f)
        val enter = LinearOutSlowInEasing.transform(enterProgress)
        val exitProgress = ((timeMs - (endMs - WaitingContentPhaseMs)) / WaitingContentPhaseMs)
            .coerceIn(0f, 1f)
        return enter * (1f - exitProgress)
    }

    fun revealProgress(timeMs: Float): Float {
        val duration = (endMs - startMs - WaitingEnterEndMs - WaitingContentPhaseMs)
            .coerceAtLeast(1f)
        return ((timeMs - startMs - WaitingEnterEndMs) / duration).coerceIn(0f, 1f)
    }
}

internal fun buildLyricInterludes(lines: List<LyricLine>): List<LyricInterlude> {
    if (lines.isEmpty()) return emptyList()
    val result = ArrayList<LyricInterlude>()
    val firstStart = lines[0].timeMs
    if (firstStart > LYRIC_INTERLUDE_THRESHOLD_MS) {
        result += LyricInterlude(nextIndex = 0, startMs = 0L, endMs = firstStart)
    }
    var prefixEnd = Long.MIN_VALUE
    for (index in 0 until lines.lastIndex) {
        val line = lines[index]
        val nextStart = lines[index + 1].timeMs
        val rawEnd = if (line.words.isNotEmpty()) {
            line.words.last().endTimeMs
        } else {
            nextStart
        }
        val end = maxOf(rawEnd.coerceAtLeast(line.timeMs), prefixEnd)
        prefixEnd = end
        if (nextStart - end > LYRIC_INTERLUDE_THRESHOLD_MS) {
            result += LyricInterlude(nextIndex = index + 1, startMs = end, endMs = nextStart)
        }
    }
    return result
}

internal fun lyricInterludeAt(
    interludes: List<LyricInterlude>,
    positionMs: Long,
): LyricInterlude? {
    if (interludes.isEmpty()) return null
    var low = 0
    var high = interludes.lastIndex
    while (low <= high) {
        val middle = (low + high) ushr 1
        val interlude = interludes[middle]
        when {
            positionMs < interlude.startMs -> high = middle - 1
            positionMs >= interlude.endMs -> low = middle + 1
            else -> return interlude
        }
    }
    return null
}

internal fun lyricWaitingDistance(index: Int, nextIndex: Int): Int =
    if (index < nextIndex) nextIndex - index else index - nextIndex + 1

internal fun lyricWaitingDotSizeSp(fontSizeSp: Float): Float =
    (fontSizeSp - 6f).coerceAtLeast(0f) * (2f / 3f)

internal fun lyricWaitingRevealBounds(
    diameter: Float,
    progress: Float,
    fadeWidthPx: Float,
): LyricFadeBounds {
    val width = 3f * diameter
    return when {
        progress <= 0f -> LyricFadeBounds(0f, 0f)
        progress >= 1f -> LyricFadeBounds(width, width)
        else -> lyricFadeBounds(0f, width, width * progress, fadeWidthPx)
    }
}

@Composable
internal fun LyricWaitingDots(
    waiting: LyricInterlude,
    listState: LazyListState,
    rowOffset: (Int) -> Float,
    position: () -> Float,
    fontSizeSp: Float,
    centered: Boolean,
    sideInsetPx: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    Canvas(modifier = modifier.fillMaxSize()) {
        val previousIndex = waiting.nextIndex - 1
        val layout = listState.layoutInfo
        val previousItem = if (previousIndex >= 0) {
            layout.visibleItemsInfo.firstOrNull { it.index == previousIndex }
        } else {
            null
        }
        val nextItem = layout.visibleItemsInfo.firstOrNull { it.index == waiting.nextIndex }
        val centerY = when {
            previousItem != null -> previousItem.offset + previousItem.size + rowOffset(previousIndex)
            nextItem != null -> nextItem.offset + rowOffset(waiting.nextIndex) - 16.dp.toPx()
            else -> return@Canvas
        }
        val timeMs = position()
        val visibility = waiting.visibility(timeMs)
        if (visibility <= 0.001f || size.width <= 0f) return@Canvas

        val fontSizePx = with(density) { fontSizeSp.sp.toPx() }.coerceAtLeast(1f)
        val desiredDiameter = with(density) {
            (lyricWaitingDotSizeSp(fontSizeSp) + 2f).sp.toPx()
        }.coerceAtLeast(2f)
        val advance = fontSizePx
        val diameter = minOf(desiredDiameter, advance, size.width * 0.25f)
        if (diameter <= 0f) return@Canvas
        val radius = diameter * 0.5f
        val groupWidth = advance * 3f
        val cellStart = if (centered) {
            (size.width - groupWidth) / 2f
        } else {
            sideInsetPx.coerceIn(0f, (size.width - groupWidth).coerceAtLeast(0f))
        }
        val fade = lyricWaitingRevealBounds(
            diameter = diameter,
            progress = waiting.revealProgress(timeMs),
            fadeWidthPx = fontSizePx.coerceIn(1f, 36f),
        )
        val activeColor = color
        val inactiveColor = color.copy(alpha = color.alpha * WaitingInactiveAlpha)
        val transitionScale = WaitingMinScale + (1f - WaitingMinScale) * visibility
        val pivot = Offset(cellStart + groupWidth / 2f, centerY)
        scale(transitionScale, transitionScale, pivot) {
            for (index in 0 until 3) {
                val centerX = cellStart + advance * (index + 0.5f)
                val segmentStart = index * diameter
                val segmentEnd = (index + 1) * diameter
                val center = Offset(centerX, centerY)
                when {
                    fade.endX <= segmentStart -> drawCircle(
                        color = inactiveColor,
                        radius = radius,
                        center = center,
                        alpha = visibility,
                    )
                    fade.startX >= segmentEnd -> drawCircle(
                        color = activeColor,
                        radius = radius,
                        center = center,
                        alpha = visibility,
                    )
                    else -> drawCircle(
                        brush = Brush.horizontalGradient(
                            colors = listOf(activeColor, inactiveColor),
                            startX = centerX - radius + (fade.startX - segmentStart),
                            endX = centerX - radius + (fade.endX - segmentStart),
                        ),
                        radius = radius,
                        center = center,
                        alpha = visibility,
                    )
                }
            }
        }
    }
}
