package com.example.audioplayer

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** .ape 는 [ApeDataSource] 로, 나머지는 파일 그대로 읽는다. */
@OptIn(UnstableApi::class)
class AudioDataSource : DataSource {
    private val listeners = mutableListOf<TransferListener>()
    private var source: DataSource? = null

    override fun addTransferListener(listener: TransferListener) {
        listeners += listener
    }

    override fun open(spec: DataSpec): Long {
        val opened = if (isApe(spec.uri.path.orEmpty())) ApeDataSource() else FileDataSource()
        listeners.forEach(opened::addTransferListener)
        source = opened
        return opened.open(spec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int) = source!!.read(buffer, offset, length)
    override fun getUri(): Uri? = source?.uri
    override fun close() {
        source?.close()
        source = null
    }
}

/**
 * APE 를 디코딩해 WAV 파일처럼 보이게 하는 DataSource. 덕분에 ExoPlayer 의 WAV 재생과 탐색을 그대로 쓴다.
 * URI 에 CUE 구간([CueRange])이 있으면 그 구간만의 WAV 가 되므로, 트랙이 샘플 단위로 정확히 이어진다.
 */
@OptIn(UnstableApi::class)
private class ApeDataSource : BaseDataSource(false) {
    private var uri: Uri? = null
    private var decoder: ApeDecoder? = null
    private var opened = false

    private var header = ByteArray(0)
    private var headerPosition = 0
    private var remaining = 0L

    /** 디코딩했지만 아직 넘겨주지 않은 PCM */
    private var pcm = ByteArray(0)
    private var pcmPosition = 0
    private var pcmLimit = 0

    override fun open(spec: DataSpec): Long {
        uri = spec.uri
        transferInitializing(spec)
        val d = ApeDecoder(spec.uri.path!!).also { decoder = it }
        val range = CueRange.of(spec.uri)
        val start = range.startSample(d.sampleRate).coerceAtMost(d.totalBlocks)
        val end = (range.endSample(d.sampleRate) ?: d.totalBlocks).coerceIn(start, d.totalBlocks)

        header = wavHeader(d, end - start)
        val total = header.size + (end - start) * d.blockAlign
        if (spec.position > total) {
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        remaining = total - spec.position
        if (spec.length != C.LENGTH_UNSET.toLong()) remaining = minOf(remaining, spec.length)

        headerPosition = minOf(spec.position, header.size.toLong()).toInt()
        val dataPosition = spec.position - headerPosition
        pcm = ByteArray(BLOCKS_PER_READ * d.blockAlign)
        pcmLimit = 0
        pcmPosition = 0
        val block = start + dataPosition / d.blockAlign
        if (remaining > 0 && block < d.totalBlocks) {
            d.seek(block)
            val skip = (dataPosition % d.blockAlign).toInt()
            if (skip > 0) {
                decode(d)
                pcmPosition = skip
            }
        }
        opened = true
        transferStarted(spec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val wanted = minOf(length.toLong(), remaining).toInt()
        val count: Int
        if (headerPosition < header.size) {
            count = minOf(wanted, header.size - headerPosition)
            header.copyInto(buffer, offset, headerPosition, headerPosition + count)
            headerPosition += count
        } else {
            if (pcmPosition == pcmLimit) decode(decoder!!)
            count = minOf(wanted, pcmLimit - pcmPosition)
            pcm.copyInto(buffer, offset, pcmPosition, pcmPosition + count)
            pcmPosition += count
        }
        remaining -= count
        bytesTransferred(count)
        return count
    }

    private fun decode(d: ApeDecoder) {
        pcmPosition = 0
        pcmLimit = d.read(pcm, BLOCKS_PER_READ) * d.blockAlign
        if (pcmLimit == 0) throw IOException("APE 파일이 중간에 끝났습니다")
    }

    override fun getUri() = uri

    override fun close() {
        uri = null
        decoder?.close()
        decoder = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    private companion object {
        const val BLOCKS_PER_READ = 4096
    }
}

private fun wavHeader(d: ApeDecoder, blocks: Long): ByteArray {
    val dataBytes = blocks * d.blockAlign
    val large = dataBytes > 0xFFFFFFFFL - 100 // 4GB 이상이면 RF64
    fun ByteBuffer.tag(s: String) = put(s.toByteArray(Charsets.US_ASCII))
    val size = if (large) 80 else 44
    return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply {
        tag(if (large) "RF64" else "RIFF")
        putInt(if (large) -1 else (dataBytes + size - 8).toInt())
        tag("WAVE")
        if (large) {
            tag("ds64").putInt(28)
            putLong(dataBytes + size - 8).putLong(dataBytes).putLong(blocks).putInt(0)
        }
        tag("fmt ").putInt(16)
        putShort(if (d.isFloat) 3 else 1).putShort(d.channels.toShort())
        putInt(d.sampleRate).putInt(d.sampleRate * d.blockAlign)
        putShort(d.blockAlign.toShort()).putShort(d.bitsPerSample.toShort())
        tag("data").putInt(if (large) -1 else dataBytes.toInt())
    }.array()
}
