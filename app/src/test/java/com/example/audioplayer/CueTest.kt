package com.example.audioplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CueTest {
    @Test fun singleImage() {
        val sheet = parseCue(
            """
            REM GENRE Pop
            PERFORMER "가수"
            TITLE "앨범"
            FILE "a b.wav" WAVE
              TRACK 01 AUDIO
                TITLE "첫 곡"
                INDEX 01 00:00:00
              TRACK 02 AUDIO
                TITLE "Say "Hi""
                PERFORMER 다른 가수
                INDEX 00 03:10:00
                INDEX 01 03:12:37
            """.trimIndent()
        )
        assertEquals("앨범", sheet.title)
        assertEquals("가수", sheet.performer)
        val (a, b) = sheet.tracks
        assertEquals("a b.wav", a.file)
        assertEquals(0L, a.start)
        assertEquals((192L * 75 + 37), a.end)
        assertNull(a.performer)
        assertEquals("Say \"Hi\"", b.title)
        assertEquals("다른 가수", b.performer)
        assertNull(b.end)
    }

    @Test fun filePerTrack() {
        val sheet = parseCue("FILE 1.ape WAVE\nTRACK 01 AUDIO\nINDEX 01 00:00:00\nFILE 2.ape WAVE\nTRACK 02 AUDIO\nINDEX 01 00:00:00")
        assertEquals(listOf("1.ape", "2.ape"), sheet.tracks.map { it.file })
        assertEquals(listOf(null, null), sheet.tracks.map { it.end })
    }

    @Test fun cp949() = assertEquals("한글", decodeText("한글".toByteArray(charset("MS949"))))
}
