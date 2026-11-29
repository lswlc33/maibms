package io.github.lswlc33.maibms.protocol

/**
 * 旧 ANT 原始帧：AA55AAFF + 134B 数据 + BE16 累加校验，共 140B。
 * 依据 Motexa v2.9.6beta native frame() 的 0x12E8..0x1330 静态分支。
 * 仅负责边界与校验，不解释物理量，也不接入新版 RealtimeDecoder 或当前轮询。
 */
class LegacyAntFrameParser {
    private val buffer = ByteArray(FRAME_SIZE)
    private var size = 0

    val buffered: Int get() = size

    /** 会话结束或切换设备时，丢弃尚未收全的旧帧。 */
    fun reset() { size = 0 }

    /** 返回包含帧头和校验的原始帧副本；内部接收缓冲始终不超过 140B。 */
    fun feed(bytes: ByteArray, from: Int = 0, to: Int = bytes.size): List<ByteArray> {
        require(from in 0..bytes.size && to in from..bytes.size)
        val frames = ArrayList<ByteArray>()
        for (index in from until to) {
            buffer[size++] = bytes[index]
            retainHeaderCandidate()
            if (size < FRAME_SIZE) continue
            var sum = 0
            for (i in 4 until 138) sum += buffer[i].toInt() and 0xFF
            val expected = ((buffer[138].toInt() and 0xFF) shl 8) or
                (buffer[139].toInt() and 0xFF)
            if ((sum and 0xFFFF) == expected) {
                frames.add(buffer.copyOf())
                size = 0
            } else {
                // 候选内部可能已有下一帧头，不能整块丢弃 140B。
                discardFirst()
                retainHeaderCandidate()
            }
        }
        return frames
    }

    private fun retainHeaderCandidate() {
        while (size >= 4 && !hasHeader()) discardFirst()
    }

    private fun hasHeader(): Boolean =
        buffer[0] == 0xAA.toByte() && buffer[1] == 0x55.toByte() &&
            buffer[2] == 0xAA.toByte() && buffer[3] == 0xFF.toByte()

    private fun discardFirst() {
        buffer.copyInto(buffer, 0, 1, size)
        size--
    }

    companion object {
        const val FRAME_SIZE = 140
    }
}
