package com.example.audioplayer

import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * 앱을 종료할 때 음악을 멈춘다. pause 할 때 듣던 위치가 저장되고(다음 실행 때 복원),
 * 목록까지 비워야 알림이 사라진다.
 */
fun Player.shutDown() {
    pause()
    stop()
    clearMediaItems()
}

/** 화면이 꺼지거나 앱을 벗어나도 재생을 계속하는 서비스. 알림과 잠금 화면, 이어폰 버튼으로 조작할 수 있다. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService(), MediaSession.Callback, Player.Listener {
    private lateinit var settings: AppSettings
    private lateinit var player: ExoPlayer
    private var session: MediaSession? = null

    /** 한 곡도 제대로 끝나지 않은 채 연달아 실패한 횟수 */
    private var failures = 0

    /** 재생 중에 앱이 강제로 종료되어도 듣던 위치를 잃지 않게 한다. */
    private val handler = Handler(Looper.getMainLooper())
    private val autoSave = object : Runnable {
        override fun run() {
            saveLast()
            handler.postDelayed(this, AUTO_SAVE_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        settings = AppSettings(this)
        val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory({ AudioDataSource() }, extractors))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.repeatMode = settings.repeatMode
        player.shuffleModeEnabled = settings.shuffle
        player.addListener(this)
        session = MediaSession.Builder(this, player)
            .setCallback(this)
            .setSessionActivity(
                PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            )
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    /** URI 는 컨트롤러에서 전달되지 않으므로 mediaId([Track.id])로 되살린다. */
    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> {
        failures = 0
        return Futures.immediateFuture(mediaItems.mapTo(mutableListOf()) { it.buildUpon().setUri(it.mediaId).build() })
    }

    override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) failures = 0
        // 이전 목록을 멈춘 상태로 되살릴 때는 저장된 위치를 지우지 않는다.
        if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) saveLast()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        saveLast()
        handler.removeCallbacks(autoSave)
        if (isPlaying) handler.postDelayed(autoSave, AUTO_SAVE_MS)
    }

    override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK) saveLast()
    }

    override fun onRepeatModeChanged(repeatMode: Int) { settings.repeatMode = repeatMode }
    override fun onShuffleModeEnabledChanged(enabled: Boolean) { settings.shuffle = enabled }

    /** 재생할 수 없는 곡은 건너뛴다. 모든 곡이 실패하면 멈춘다. */
    override fun onPlayerError(error: PlaybackException) {
        if (++failures < player.mediaItemCount && player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            player.prepare()
        }
    }

    /** 최근 앱 목록에서 앱을 밀어서 닫으면 음악도 멈춘다. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        player.shutDown()
        stopSelf()
    }

    private fun saveLast() {
        player.currentMediaItem?.let { settings.saveLast(it.mediaId, player.currentPosition) }
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoSave)
        saveLast()
        session?.release()
        session = null
        player.release()
        super.onDestroy()
    }

    private companion object {
        const val AUTO_SAVE_MS = 5000L
    }
}
