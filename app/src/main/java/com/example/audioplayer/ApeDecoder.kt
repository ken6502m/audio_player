package com.example.audioplayer

import java.io.Closeable
import java.io.IOException

/** Monkey's Audio(.ape) 파일을 PCM 으로 디코딩한다. 블록 = 모든 채널의 샘플 한 개씩 */
class ApeDecoder(path: String) : Closeable {
    private var handle = nativeOpen(path.toByteArray()).also {
        // 64비트 포인터는 음수로 보일 수도 있으므로(태그 포인터) 오류 코드 범위만 검사한다.
        if (it in -MAX_ERROR..0) throw IOException("APE 파일을 열 수 없습니다 (${-it}): $path")
    }
    private val info = nativeInfo(handle)

    val sampleRate = info[0].toInt()
    val bitsPerSample = info[1].toInt()
    val channels = info[2].toInt()
    val blockAlign = info[3].toInt()
    val totalBlocks = info[4]
    val isFloat = info[5] != 0L

    fun seek(block: Long) {
        val error = nativeSeek(handle, block)
        if (error != 0) throw IOException("APE 탐색 오류 ($error)")
    }

    /** @return 읽은 블록 수. 끝이면 0 */
    fun read(buffer: ByteArray, blocks: Int): Int {
        val count = nativeRead(handle, buffer, minOf(blocks, buffer.size / blockAlign))
        if (count < 0) throw IOException("APE 디코딩 오류 (${-count})")
        return count
    }

    override fun close() {
        if (handle != 0L) nativeClose(handle)
        handle = 0
    }

    private external fun nativeOpen(path: ByteArray): Long
    private external fun nativeInfo(handle: Long): LongArray
    private external fun nativeSeek(handle: Long, block: Long): Int
    private external fun nativeRead(handle: Long, buffer: ByteArray, blocks: Int): Int
    private external fun nativeClose(handle: Long)

    private companion object {
        const val MAX_ERROR = 10_000L
        init { System.loadLibrary("apedecoder") }
    }
}
