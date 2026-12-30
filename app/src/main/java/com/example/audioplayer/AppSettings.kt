package com.example.audioplayer

import android.content.Context
import android.content.res.Configuration
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.media3.common.Player
import java.io.File

/** SharedPreferences 에 저장되는 설정. 화면에 쓰이는 값은 Compose 상태라 즉시 반영된다. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private var _folder by mutableStateOf(
        File(
            prefs.getString("folder", null)
                ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).path
        )
    )
    private var _dark by mutableStateOf(
        prefs.getBoolean(
            "dark",
            context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
        )
    )

    var defaultFolder: File
        get() = _folder
        set(v) { _folder = v; prefs.edit { putString("folder", v.path) } }
    var dark: Boolean
        get() = _dark
        set(v) { _dark = v; prefs.edit { putBoolean("dark", v) } }

    var repeatMode: Int
        get() = prefs.getInt("repeat", Player.REPEAT_MODE_ALL)
        set(v) = prefs.edit { putInt("repeat", v) }
    var shuffle: Boolean
        get() = prefs.getBoolean("shuffle", false)
        set(v) = prefs.edit { putBoolean("shuffle", v) }

    /** 마지막으로 재생한 곡의 [Track.id] 와 위치(ms) */
    val lastTrack: String? get() = prefs.getString("lastTrack", null)
    val lastPosition: Long get() = prefs.getLong("lastPosition", 0)
    fun saveLast(track: String, position: Long) =
        prefs.edit { putString("lastTrack", track); putLong("lastPosition", position) }
}
