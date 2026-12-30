package com.example.audioplayer

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { LIST, SETTINGS, FOLDER_PICKER }

/** 화면에 보이는 재생 상태 */
data class NowPlaying(
    val item: MediaItem,
    val isPlaying: Boolean,
    val duration: Long,
    val repeatMode: Int,
    val shuffle: Boolean,
) {
    /** 재생 중인 곡이 있는 폴더 */
    val folder: File? = trackFile(item.mediaId)?.parentFile
}

/** [Track.id] 가 가리키는 파일 */
private fun trackFile(id: String) = Uri.parse(id).path?.let(::File)

class PlayerViewModel(app: Application) : AndroidViewModel(app), Player.Listener {
    val settings = AppSettings(app)

    var screen by mutableStateOf(Screen.LIST)
        private set
    var hasAccess by mutableStateOf(false)
        private set

    /** 목록에 보이는 폴더. null 이면 저장소(내장/SD) 선택 목록 */
    var folder by mutableStateOf<File?>(settings.defaultFolder)
        private set
    var storages by mutableStateOf(findStorages(app))
        private set
    var listing by mutableStateOf<Listing?>(null)
        private set
    var now by mutableStateOf<NowPlaying?>(null)
        private set
    var position by mutableLongStateOf(0)
        private set

    private var listJob: Job? = null
    private var restored = false
    private var exitHintAt = Long.MIN_VALUE / 2

    private var controller: MediaController? = null
    private val controllerFuture =
        MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()

    init {
        controllerFuture.addListener({
            controller = runCatching { controllerFuture.get() }.getOrNull()?.also { it.addListener(this) }
            refresh()
            restoreLast()
        }, ContextCompat.getMainExecutor(app))
    }

    override fun onCleared() = MediaController.releaseFuture(controllerFuture)

    /** 액티비티가 화면에 나타날 때마다 호출 */
    fun onResume(access: Boolean) {
        hasAccess = access
        if (!access) return
        restoreLast()
        if (screen == Screen.LIST) showFolder(folder)
    }

    /** 처음 시작할 때 마지막에 듣던 폴더를 열고, 재생 중이 아니면 듣던 곡을 멈춘 상태로 준비한다. */
    private fun restoreLast() {
        val c = controller ?: return
        if (restored || !hasAccess) return
        restored = true
        val id = c.currentMediaItem?.mediaId ?: settings.lastTrack ?: return
        val dir = trackFile(id)?.takeIf { it.isFile }?.parentFile ?: return
        showFolder(dir)
        if (c.mediaItemCount > 0) return
        viewModelScope.launch {
            val tracks = withContext(Dispatchers.IO) { listFolder(dir) }.tracks
            val index = tracks.indexOfFirst { it.id == id }
            if (index >= 0 && c.mediaItemCount == 0) {
                c.setMediaItems(tracks.map(Track::toMediaItem), index, settings.lastPosition)
                c.prepare()
            }
        }
    }

    // ---------- 재생 ----------

    /** 고른 곡부터 같은 폴더의 모든 곡을 이어서 재생한다. */
    fun play(track: Track) {
        val c = controller ?: return
        val tracks = listing?.tracks ?: return
        c.setMediaItems(tracks.map(Track::toMediaItem), tracks.indexOf(track), 0)
        c.prepare()
        c.play()
    }

    fun togglePlay() = controller?.run {
        if (isPlaying) pause() else {
            if (playbackState == Player.STATE_IDLE) prepare()
            if (playbackState == Player.STATE_ENDED) seekToDefaultPosition()
            play()
        }
    }

    fun previous() = controller?.seekToPrevious()
    fun next() = controller?.seekToNext()
    fun toggleShuffle() = controller?.run { shuffleModeEnabled = !shuffleModeEnabled }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        position = ms
    }

    /** 전체 반복 → 한 곡 반복 → 반복 안 함 */
    fun cycleRepeat() = controller?.run {
        repeatMode = when (repeatMode) {
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
            else -> Player.REPEAT_MODE_ALL
        }
        toast(
            when (repeatMode) {
                Player.REPEAT_MODE_ALL -> "폴더 전체 반복"
                Player.REPEAT_MODE_ONE -> "한 곡 반복"
                else -> "반복 안 함"
            }
        )
    }

    fun updatePosition() {
        position = controller?.currentPosition ?: 0
    }

    override fun onEvents(player: Player, events: Player.Events) = refresh()

    override fun onPlayerError(error: PlaybackException) =
        toast("재생할 수 없습니다: ${controller?.currentMediaItem?.mediaMetadata?.title ?: ""}")

    private fun refresh() {
        val c = controller
        now = c?.currentMediaItem?.let {
            NowPlaying(
                it,
                c.isPlaying,
                c.duration.takeIf { d -> d != C.TIME_UNSET } ?: 0,
                c.repeatMode,
                c.shuffleModeEnabled,
            )
        }
        updatePosition()
    }

    // ---------- 폴더 ----------

    fun showParent() = showFolder(folder?.let(storages::parentOf))

    fun showFolder(dir: File?) {
        storages = findStorages(getApplication())
        if (dir != folder) listing = null
        folder = dir
        listJob?.cancel()
        if (dir == null) return
        listJob = viewModelScope.launch {
            listing = withContext(Dispatchers.IO) { listFolder(dir) }
        }
    }

    fun openSettings() {
        screen = Screen.SETTINGS
    }

    fun openFolderPicker() {
        screen = Screen.FOLDER_PICKER
    }

    fun pickFolder(dir: File?) {
        if (dir != null) {
            settings.defaultFolder = dir
            folder = dir
            listing = null
        }
        screen = Screen.SETTINGS
    }

    /** @return 화면을 닫아야 하면 true */
    fun back(): Boolean {
        val time = SystemClock.uptimeMillis()
        when (screen) {
            Screen.SETTINGS -> {
                screen = Screen.LIST
                showFolder(folder)
            }
            Screen.FOLDER_PICKER -> screen = Screen.SETTINGS
            Screen.LIST -> when {
                // 기본 폴더의 하위면 한 단계 위로, 기본 폴더 바깥이면 기본 폴더로
                hasAccess && folder != settings.defaultFolder ->
                    showFolder(folder?.takeIf { it.startsWith(settings.defaultFolder) }?.parentFile ?: settings.defaultFolder)
                time - exitHintAt < EXIT_HINT_MS -> {
                    controller?.shutDown()
                    return true
                }
                else -> {
                    exitHintAt = time
                    toast("한 번 더 누르면 종료됩니다")
                }
            }
        }
        return false
    }

    private fun toast(message: String) =
        Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show()

    private companion object {
        const val EXIT_HINT_MS = 2000L
    }
}
