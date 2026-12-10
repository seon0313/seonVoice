package com.seonvoice.core.analysis

/** 임의 길이 청크 → frameSize 길이, hopSize 간격의 겹치는 프레임 */
class Framer(
    val sampleRate: Int,
    val frameSize: Int,
    val hopSize: Int,
    private val onFrame: (samples: FloatArray, timeSec: Double) -> Unit,
) {
    private val buffer = FloatArray(frameSize)
    private var filled = 0
    private var total = 0L

    init {
        require(hopSize in 1..frameSize)
    }

    fun push(chunk: FloatArray, length: Int = chunk.size) {
        var offset = 0
        while (offset < length) {
            val n = minOf(frameSize - filled, length - offset)
            System.arraycopy(chunk, offset, buffer, filled, n)
            filled += n
            offset += n
            total += n
            if (filled == frameSize) {
                onFrame(buffer.copyOf(), total.toDouble() / sampleRate)
                System.arraycopy(buffer, hopSize, buffer, 0, frameSize - hopSize)
                filled -= hopSize
            }
        }
    }

    fun reset() {
        filled = 0
        total = 0
    }
}
