package com.example.audioplayer

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/** CUE 시트의 시간 단위: 1초 = 75프레임 */
const val CUE_FPS = 75

class CueTrack(
    /** FILE 에 적힌 이름 */
    val file: String,
    val number: Int,
    val title: String?,
    val performer: String?,
    val start: Long,
    /** 같은 파일의 다음 트랙 시작. 마지막 트랙이면 null(파일 끝까지) */
    val end: Long?,
)

class CueSheet(val title: String?, val performer: String?, val tracks: List<CueTrack>)

private val TOKEN = Regex("\"([^\"]*)\"|(\\S+)")
private val TIME = Regex("(\\d+):(\\d+):(\\d+)")

fun parseCue(text: String): CueSheet {
    class Draft(val file: String, val number: Int) {
        var title: String? = null
        var performer: String? = null
        var start: Long? = null
    }

    var albumTitle: String? = null
    var albumPerformer: String? = null
    var file: String? = null
    val drafts = mutableListOf<Draft>()
    var track: Draft? = null

    for (line in text.lines()) {
        val words = TOKEN.findAll(line).map { m -> m.groups[1]?.value ?: m.value }.toList()
        val command = words.firstOrNull()?.uppercase() ?: continue
        val rest = line.trim().drop(command.length).trim()
        // 따옴표 없이 쓴 값도 받아들인다.
        val value = if (rest.startsWith('"')) rest.drop(1).substringBeforeLast('"') else rest
        when (command) {
            "FILE" -> {
                file = if (rest.startsWith('"')) value else rest.substringBeforeLast(' ')
                track = null
            }
            "TRACK" -> track = file?.takeIf { words.getOrNull(2)?.uppercase() ?: "AUDIO" == "AUDIO" }
                ?.let { Draft(it, words.getOrNull(1)?.toIntOrNull() ?: (drafts.size + 1)) }
                ?.also { drafts += it }
            "TITLE" -> if (track != null) track.title = value else if (drafts.isEmpty()) albumTitle = value
            "PERFORMER" -> if (track != null) track.performer = value else if (drafts.isEmpty()) albumPerformer = value
            "INDEX" -> if (words.getOrNull(1)?.toIntOrNull() == 1) {
                TIME.matchEntire(words.getOrNull(2).orEmpty())?.destructured?.let { (m, s, f) ->
                    track?.start = (m.toLong() * 60 + s.toLong()) * CUE_FPS + f.toLong()
                }
            }
        }
    }

    val valid = drafts.filter { it.start != null }
    return CueSheet(
        albumTitle?.ifBlank { null },
        albumPerformer?.ifBlank { null },
        valid.mapIndexedNotNull { i, d ->
            val start = d.start!!
            val end = valid.getOrNull(i + 1)?.takeIf { it.file == d.file }?.start
            if (end != null && end <= start) null
            else CueTrack(d.file, d.number, d.title?.ifBlank { null }, d.performer?.ifBlank { null }, start, end)
        },
    )
}

/** BOM → UTF-8(엄격) → CP949 순으로 인코딩을 판별한다. */
fun decodeText(b: ByteArray): String {
    fun at(i: Int) = if (i < b.size) b[i].toInt() and 0xFF else -1
    val text = when {
        at(0) == 0xFF && at(1) == 0xFE -> String(b, Charsets.UTF_16LE)
        at(0) == 0xFE && at(1) == 0xFF -> String(b, Charsets.UTF_16BE)
        else -> try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString()
        } catch (e: CharacterCodingException) {
            String(b, koreanCharset)
        }
    }
    return text.removePrefix("\uFEFF")
}

private val koreanCharset: Charset =
    listOf("x-windows-949", "MS949", "EUC-KR").first { Charset.isSupported(it) }.let(Charset::forName)
