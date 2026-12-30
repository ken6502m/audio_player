package com.example.audioplayer

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceUtil
import androidx.media3.datasource.DataSpec
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** assets 의 test.ape(원본 test.wav, 44.1kHz 16bit 스테레오)가 원본과 똑같이 디코딩되는지 확인한다. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class ApeDataSourceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val ape = File(instrumentation.targetContext.cacheDir, "한글 😀.ape").apply {
        instrumentation.context.assets.open("test.ape").use { input -> outputStream().use { input.copyTo(it) } }
    }
    private val pcm = instrumentation.context.assets.open("test.wav").use { it.readBytes() }
        .let { it.copyOfRange(it.size - PCM_BYTES, it.size) }

    private fun read(range: CueRange?, position: Long = 0): ByteArray {
        val source = AudioDataSource()
        try {
            val uri = Uri.fromFile(ape).buildUpon().fragment(range?.toString()).build()
            val length = source.open(DataSpec(uri, position, -1))
            return DataSourceUtil.readToEnd(source).also { assertEquals(length, it.size.toLong()) }
        } finally {
            source.close()
        }
    }

    @Test fun wholeFile() = assertArrayEquals(pcm, read(null).drop(WAV_HEADER).toByteArray())

    @Test fun seeking() {
        val all = read(null)
        for (p in listOf(0, 1, 43, 44, 45, 47, 100_001, 400_000, all.size - 3, all.size)) {
            assertArrayEquals("position $p", all.copyOfRange(p, all.size), read(null, p.toLong()))
        }
    }

    @Test fun cueTracksJoinSeamlessly() {
        val parts = listOf(CueRange(0, 100), CueRange(100, 151), CueRange(151, null))
        assertArrayEquals(pcm, parts.flatMap { read(it).drop(WAV_HEADER) }.toByteArray())
    }

    private companion object {
        const val WAV_HEADER = 44
        const val PCM_BYTES = 44100 * 4 * 3
    }
}
