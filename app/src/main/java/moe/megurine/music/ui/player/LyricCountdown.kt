package moe.megurine.music.ui.player

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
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
    nextText: String,
    listState: LazyListState,
    rowOffset: (Int) -> Float,
    placedWaitingIndex: Int?,
    retentionReservePx: Int,
    position: () -> Float,
    fontSizeSp: Float,
    fontWeight: Int,
    centered: Boolean,
    sideInsetPx: Float,
    availableWidthPx: Float,
    dotsCenterFromNextTop: Float,
    waitHeightPx: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val textMeasurer = rememberTextMeasurer()
    val alignFraction = animateFloatAsState(
        targetValue = if (centered) 1f else 0f,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "waitingDotsAlignment",
    )
    val fontSizePx = with(density) { fontSizeSp.sp.toPx() }.coerceAtLeast(1f)
    val desiredDiameter = with(density) {
        (lyricWaitingDotSizeSp(fontSizeSp) + 2f).sp.toPx()
    }.coerceAtLeast(0f)
    val textStyle = remember(fontSizeSp, fontWeight) {
        TextStyle(
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight(fontWeight),
            lineHeight = (fontSizeSp * 1.43f).sp,
        )
    }
    val widthConstraint = availableWidthPx.roundToInt().coerceAtLeast(1)
    val shaped = remember(
        nextText,
        textStyle,
        widthConstraint,
        density,
        layoutDirection,
    ) {
        if (nextText.isEmpty()) {
            null
        } else {
            textMeasurer.measure(
                text = nextText,
                style = textStyle,
                overflow = TextOverflow.Visible,
                softWrap = true,
                maxLines = Int.MAX_VALUE,
                constraints = Constraints(maxWidth = widthConstraint),
                layoutDirection = layoutDirection,
            )
        }
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        if (placedWaitingIndex != waiting.nextIndex) return@Canvas
        if (shaped == null || shaped.lineCount == 0 || size.width <= 0f) return@Canvas
        val nextItem = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == waiting.nextIndex } ?: return@Canvas
        val timeMs = position()
        val visibility = waiting.visibility(timeMs)
        if (visibility <= 0.001f) return@Canvas

        // LazyColumn is placed at -retentionReservePx by lyricRetentionLayout; the overlay
        // shares the viewport box, so remove that offset to get next-row top in canvas space.
        val centerY = nextItem.offset - retentionReservePx +
            rowOffset(waiting.nextIndex) + dotsCenterFromNextTop
        val lineLeft = shaped.getLineLeft(0)
        val lineRight = shaped.getLineRight(0)
        val rtl = shaped.getParagraphDirection(0) == ResolvedTextDirection.Rtl
        val alignmentOffset =
            ((availableWidthPx - (lineRight - lineLeft)) / 2f - lineLeft) * alignFraction.value
        val positionedLeft = sideInsetPx + lineLeft + alignmentOffset
        val positionedRight = sideInsetPx + lineRight + alignmentOffset
        val advanceMagnitude = lyricWaitingDotAdvancePx(fontSizePx)
            .coerceAtMost(availableWidthPx / 3f)
        val advance = if (rtl) -advanceMagnitude else advanceMagnitude
        val firstCell = if (advance < 0f) {
            positionedRight + advance * 0.5f
        } else {
            positionedLeft + advance * 0.5f
        }
        val centers = lyricWaitingDotCenters(emptyList(), firstCell, advance)
        val firstCenter = centers.min()
        val lastCenter = centers.max()
        val minSpacing = centers.sorted().zipWithNext { a, b -> b - a }.min()
        val maxDiameter = minOf(desiredDiameter, waitHeightPx * 0.5f, minSpacing)
        // Keep all three dots inside the viewport, even when the row is short.
        val diameter = minOf(
            maxDiameter,
            2f * firstCenter,
            2f * (size.width - lastCenter),
        )
        if (diameter <= 0f) return@Canvas
        val radius = diameter * 0.5f
        val fade = lyricWaitingRevealBounds(
            diameter = diameter,
            progress = waiting.revealProgress(timeMs),
            fadeWidthPx = fontSizePx.coerceIn(1f, 36f),
        )
        val activeColor = color
        val inactiveColor = color.copy(alpha = color.alpha * WaitingInactiveAlpha)
        val transitionScale = WaitingMinScale + (1f - WaitingMinScale) * visibility
        val pivot = Offset((firstCenter + lastCenter) * 0.5f, centerY)
        val effectScale = (fontSizePx / 72f).coerceAtLeast(0f)
        scale(transitionScale, transitionScale, pivot) {
            for (index in centers.indices) {
                val centerX = centers[index]
                val segmentStart = index * diameter
                val segmentEnd = (index + 1) * diameter
                val rise = lyricRevealFloatOffset(
                    lyricGlyphRevealProgress(segmentStart, segmentEnd, fade),
                ) * effectScale
                val center = Offset(centerX, centerY + rise)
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

internal fun lyricWaitingDotAdvancePx(fontSizePx: Float): Float =
    fontSizePx.coerceAtLeast(1f)

internal fun lyricWaitingDotCenters(
    glyphCenters: List<Float>,
    firstCellCenter: Float,
    cellAdvance: Float,
): List<Float> {
    val edge = if (cellAdvance < 0f) glyphCenters.minOrNull() else glyphCenters.maxOrNull()
    return List(3) { index ->
        glyphCenters.getOrNull(index) ?: if (edge != null) {
            edge + (index - glyphCenters.lastIndex) * cellAdvance
        } else {
            firstCellCenter + index * cellAdvance
        }
    }
}
