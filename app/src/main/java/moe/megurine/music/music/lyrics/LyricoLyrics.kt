package moe.megurine.music.music.lyrics

import org.json.JSONArray
import org.json.JSONObject

object LyricoLyrics {
    private const val MINUTE_MS = 60_000L
    private const val SECOND_MS = 1_000L
    private val RAW_TYPES = setOf(
        "rawPlainLrc",
        "rawVerbatimLrc",
        "rawEnhancedLrc",
        "rawMultiPersonEnhancedLrc",
        "rawTtml",
    )

    fun toResult(payload: JSONObject): LyricResult? {
        if (payload.optBoolean("notFound", false)) return null
        val type = payload.optString("type")
        if (type in RAW_TYPES) {
            return payload.optString(type).takeIf { it.isNotBlank() }?.let { LyricResult(it, "", "") }
        }
        val original = payload.optJSONArray("original") ?: return null
        val lyric = buildLrc(original) ?: return null
        val translation = payload.optJSONArray("translated")?.let { buildLrc(it) }.orEmpty()
        val roman = payload.optJSONArray("romanization")?.let { buildLrc(it) }.orEmpty()
        return LyricResult(lyric, translation, roman)
    }

    private fun buildLrc(rows: JSONArray): String? {
        val out = StringBuilder()
        for (index in 0 until rows.length()) {
            val row = rows.optJSONArray(index) ?: continue
            val start = number(row.opt(0)) ?: continue
            if (start < 0L) continue
            val line = StringBuilder()
            line.append('[').append(timeText(start)).append(']')
            when (val content = row.opt(2)) {
                is JSONArray -> {
                    for (wordIndex in 0 until content.length()) {
                        val word = content.optJSONArray(wordIndex) ?: continue
                        val wordStart = number(word.opt(0)) ?: start
                        val text = word.optString(2)
                        if (text.isEmpty()) continue
                        line.append('<').append(timeText(wordStart.coerceAtLeast(0L))).append('>').append(text)
                    }
                }
                null -> Unit
                else -> line.append(content.toString())
            }
            if (line.length <= 11) continue
            out.append(line).append('\n')
        }
        return out.toString().ifBlank { null }
    }

    private fun number(value: Any?): Long? = when (value) {
        is Number -> value.toLong()
        is String -> value.trim().toLongOrNull() ?: value.trim().toDoubleOrNull()?.toLong()
        else -> null
    }

    private fun timeText(value: Long): String {
        val total = value.coerceAtLeast(0L)
        val minute = total / MINUTE_MS
        val second = (total % MINUTE_MS) / SECOND_MS
        val milli = total % SECOND_MS
        return minute.toString().padStart(2, '0') + ":" +
            second.toString().padStart(2, '0') + "." +
            milli.toString().padStart(3, '0')
    }
}
