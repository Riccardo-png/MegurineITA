package moe.megurine.music

/** Legge dal tombstone (protobuf) di un crash nativo il messaggio e lo stack del thread caduto. */
internal object Tombstone {
    private const val TID = 6
    private const val ABORT_MESSAGE = 14
    private const val CAUSES = 15
    private const val THREADS = 16
    private const val MAX_FRAMES = 40

    private class Field(val number: Int, val value: Long, val bytes: ByteArray?) {
        val text: String get() = bytes?.decodeToString().orEmpty()
    }

    private fun parse(data: ByteArray): List<Field> {
        var pos = 0
        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (pos < data.size && shift < 64) {
                val b = data[pos++].toInt()
                result = result or ((b and 0x7f).toLong() shl shift)
                if (b and 0x80 == 0) break
                shift += 7
            }
            return result
        }
        val fields = mutableListOf<Field>()
        while (pos < data.size) {
            val key = varint()
            val number = (key ushr 3).toInt()
            when ((key and 7).toInt()) {
                0 -> fields.add(Field(number, varint(), null))
                1 -> pos += 8
                2 -> {
                    val length = varint().toInt()
                    if (length < 0 || length > data.size - pos) break
                    fields.add(Field(number, 0L, data.copyOfRange(pos, pos + length)))
                    pos += length
                }
                5 -> pos += 4
                else -> break
            }
        }
        return fields
    }

    private fun List<Field>.first(number: Int): Field? = firstOrNull { it.number == number }

    fun describe(data: ByteArray): String = buildString {
        val root = parse(data)
        root.first(ABORT_MESSAGE)?.let { append("Messaggio: ${it.text.take(2000)}\n") }
        root.filter { it.number == CAUSES }.forEach { cause ->
            parse(cause.bytes ?: return@forEach).first(1)?.let { append("Causa: ${it.text}\n") }
        }
        val tid = root.first(TID)?.value
        val entry = root.filter { it.number == THREADS }
            .map { parse(it.bytes ?: ByteArray(0)) }
            .firstOrNull { it.first(1)?.value == tid }
        val thread = parse(entry?.first(2)?.bytes ?: return@buildString)
        append("Thread: ${thread.first(2)?.text}\n")
        thread.filter { it.number == 4 }.take(MAX_FRAMES).forEachIndexed { index, frame ->
            val parts = parse(frame.bytes ?: ByteArray(0))
            val file = parts.first(6)?.text.orEmpty().substringAfterLast('/')
            append("#$index $file ${parts.first(4)?.text.orEmpty()}\n")
        }
    }
}
