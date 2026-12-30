package com.example.audioplayer

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.io.File
import java.io.IOException

private val EXTENSIONS = listOf("ape", "flac", "mp3")

fun isApe(path: String) = path.endsWith(".ape", ignoreCase = true)

/** 파일 안에서 CUE 트랙 하나가 차지하는 구간. URI 의 fragment 로 "시작-끝"(CUE 프레임)을 담는다. */
class CueRange(val start: Long, val end: Long?) {
    fun startSample(rate: Int) = start * rate / CUE_FPS
    fun endSample(rate: Int) = end?.let { it * rate / CUE_FPS }
    override fun toString() = "$start-${end ?: ""}"

    companion object {
        fun of(uri: Uri): CueRange {
            val fragment = uri.fragment.orEmpty()
            return CueRange(
                fragment.substringBefore('-').toLongOrNull() ?: 0,
                fragment.substringAfter('-', "").toLongOrNull(),
            )
        }
    }
}

/** 재생 목록의 한 곡. 오디오 파일 하나 또는 CUE 시트의 트랙 하나 */
class Track(
    val file: File,
    val title: String,
    val artist: String?,
    val album: String?,
    val number: Int? = null,
    val range: CueRange? = null,
) {
    val id: String = Uri.fromFile(file).buildUpon().fragment(range?.toString()).build().toString()
    val seconds: Long? = range?.end?.let { (it - range.start) / CUE_FPS }

    fun toMediaItem(): MediaItem {
        val item = MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album).build()
            )
        // APE 구간은 ApeDataSource 가 샘플 단위로 잘라 준다.
        if (range != null && !isApe(file.path)) item.setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(range.start * 1000 / CUE_FPS)
                .setEndPositionMs(range.end?.let { it * 1000 / CUE_FPS } ?: Long.MIN_VALUE)
                .build()
        )
        return item.build()
    }
}

sealed interface Row
class FolderRow(val dir: File) : Row
/** CUE 로 나뉜 앨범 파일의 제목 줄 */
class AlbumRow(val title: String, val file: File, val first: Track) : Row
class TrackRow(val track: Track) : Row

class Listing(val dir: File, val rows: List<Row>) {
    val tracks = rows.mapNotNull { (it as? TrackRow)?.track }
}

private val DIGITS = Regex("\\d+")

/** "2화"가 "10화"보다 앞에 오도록 숫자를 0으로 채운 정렬 키 */
private fun sortKey(file: File) =
    file.name.lowercase().replace(DIGITS) { it.value.padStart(12, '0') }

fun listFolders(dir: File): List<File> =
    dir.listFiles().orEmpty().filter { !it.isHidden && it.isDirectory }.sortedBy(::sortKey)

fun listFolder(dir: File): Listing {
    val files = dir.listFiles().orEmpty().filter { !it.isHidden && it.isFile }.sortedBy(::sortKey)
    val audio = files.filter { it.extension.lowercase() in EXTENSIONS }
    val cueRows = mutableMapOf<File, List<Row>>()
    for (cue in files.filter { it.extension.equals("cue", true) && it.length() < MAX_CUE_BYTES }) {
        val sheet = try { parseCue(decodeText(cue.readBytes())) } catch (e: IOException) { continue }
        for ((name, tracks) in sheet.tracks.groupBy { it.file }) {
            val file = findImage(name, cue, audio, sheet.tracks.all { it.file == name }) ?: continue
            if (file !in cueRows) cueRows[file] = rowsOf(file, sheet, tracks)
        }
    }
    val rows = audio.flatMap { file ->
        cueRows[file] ?: listOf(TrackRow(Track(file, file.nameWithoutExtension, null, dir.name)))
    }
    return Listing(dir, listFolders(dir).map(::FolderRow) + rows)
}

private const val MAX_CUE_BYTES = 1_000_000L

/**
 * CUE 의 FILE 이 가리키는 오디오 파일. 압축하면서 확장자가 바뀌었거나(예: wav → ape)
 * 파일 이름이 바뀐 경우도 많아 이름만 같은 파일, CUE 와 이름이 같은 파일 순으로 찾는다.
 */
private fun findImage(name: String, cue: File, audio: List<File>, single: Boolean): File? {
    val base = name.replace('\\', '/').substringAfterLast('/')
    fun stem(s: String) = audio.find { it.nameWithoutExtension.equals(s, true) }
    return audio.find { it.name.equals(base, true) }
        ?: stem(base.substringBeforeLast('.'))
        ?: if (single) stem(cue.nameWithoutExtension) else null
}

private fun rowsOf(file: File, sheet: CueSheet, cueTracks: List<CueTrack>): List<Row> {
    // 파일 하나가 곡 하나인 CUE 는 제목만 가져오고 자르지 않는다.
    val split = cueTracks.size > 1
    val tracks = cueTracks.map {
        Track(
            file,
            it.title ?: if (split) "트랙 ${it.number}" else file.nameWithoutExtension,
            it.performer ?: sheet.performer,
            sheet.title ?: file.nameWithoutExtension,
            it.number,
            if (split) CueRange(it.start, it.end) else null,
        )
    }
    val header = AlbumRow(
        listOfNotNull(sheet.performer, sheet.title ?: file.nameWithoutExtension).joinToString(" - "),
        file,
        tracks.first(),
    )
    return (if (split) listOf(header) else emptyList()) + tracks.map(::TrackRow)
}
