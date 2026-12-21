package com.patipan.ipcameraviewer

import android.os.Bundle
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.ui.PlayerView

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {
    private lateinit var view: PlayerView
    private var player: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        view = PlayerView(this)
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
        val frame = FrameLayout(this)
        frame.setBackgroundColor(0xFF000000.toInt())
        frame.addView(view)
        frame.padForSystemBars(0)
        setContentView(frame)
    }

    override fun onStart() {
        super.onStart()
        val uri = intent.data ?: return finish()
        val source = RtspMediaSource.Factory().setForceUseRtpTcp(true)
        connectivity().wifiNetwork()?.let { source.setSocketFactory(it.socketFactory) }
        player = ExoPlayer.Builder(this).build().also {
            view.player = it
            it.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    Toast.makeText(this@PlayerActivity,
                        "เล่นไม่ได้: ${error.errorCodeName}\nตรวจ path และรหัสผ่าน",
                        Toast.LENGTH_LONG).show()
                }
            })
            it.setMediaSource(source.createMediaSource(MediaItem.fromUri(uri)))
            it.prepare()
            it.play()
        }
    }

    override fun onStop() {
        view.player = null
        player?.release()
        player = null
        super.onStop()
    }
}
