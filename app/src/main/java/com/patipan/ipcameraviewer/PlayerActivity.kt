package com.patipan.ipcameraviewer

import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout

class PlayerActivity : AppCompatActivity() {
    private lateinit var video: VLCVideoLayout
    private lateinit var info: TextView
    private var vlc: LibVLC? = null
    private var player: MediaPlayer? = null
    private var fill = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        video = VLCVideoLayout(this)
        info = TextView(this).apply {
            setTextColor(0xFFFFFFFF.toInt())
            setTextIsSelectable(true)
        }
        info.setPadding(dp(32), dp(24), dp(32), dp(8))
        val page = FrameLayout(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            addView(video, FrameLayout.LayoutParams(-1, -1))
            addView(info, FrameLayout.LayoutParams(-1, -2))
            // Tap to switch between filling the screen (cropped) and the whole picture.
            setOnClickListener {
                fill = !fill
                applyScale()
                Toast.makeText(context, if (fill) "เต็มจอ" else "ภาพครบทั้งเฟรม",
                    Toast.LENGTH_SHORT).show()
            }
        }
        setContentView(page)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()
    }

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun applyScale() {
        player?.videoScale = if (fill) MediaPlayer.ScaleType.SURFACE_FIT_SCREEN
        else MediaPlayer.ScaleType.SURFACE_BEST_FIT
    }

    override fun onStart() {
        super.onStart()
        val uri = intent.data ?: return finish()
        // libVLC opens its own sockets, so bind the whole app to Wi-Fi while playing.
        connectivity().wifiNetwork()?.let { connectivity().bindProcessToNetwork(it) }

        val login = uri.userInfo.orEmpty()
        val address = uri.encodedAuthority.orEmpty().substringAfterLast('@')
        val first = uri.buildUpon().encodedAuthority(address).build()
        // If the given URL fails, also try the paths used by VStarcam-type cameras.
        val host = address.substringBefore(':')
        val urls = listOf(
            first,
            Uri.parse("rtsp://$host:10554/tcp/av0_0"),
            Uri.parse("rtsp://$host:10554/tcp/av0_1")
        ).distinct()

        val engine = LibVLC(this, arrayListOf("--rtsp-tcp"))
        val current = MediaPlayer(engine)
        vlc = engine
        player = current
        current.attachViews(video, null, false, false)
        applyScale()

        var index = 0
        fun open() {
            info.visibility = View.VISIBLE
            info.text = "กำลังเชื่อมต่อ (${index + 1}/${urls.size})\n${urls[index]}"
            val media = Media(engine, urls[index])
            media.addOption(":network-caching=600")
            if (login.isNotEmpty()) {
                media.addOption(":rtsp-user=" + login.substringBefore(':'))
                media.addOption(":rtsp-pwd=" + login.substringAfter(':', ""))
            }
            current.media = media
            media.release()
            current.play()
        }
        current.setEventListener { event ->
            when (event.type) {
                MediaPlayer.Event.Vout ->
                    if (event.voutCount > 0) {
                        info.visibility = View.GONE
                        applyScale()
                        // Prefill the address that worked next time (no password in it).
                        getSharedPreferences("MainActivity", MODE_PRIVATE).edit()
                            .putString("address", urls[index].toString()).apply()
                    }
                MediaPlayer.Event.EncounteredError, MediaPlayer.Event.EndReached -> video.post {
                    if (player !== current) return@post
                    if (index < urls.lastIndex) {
                        index++
                        current.stop()
                        open()
                    } else {
                        info.visibility = View.VISIBLE
                        info.text = "เล่นไม่ได้ทุก URL ตรวจรหัสผ่านและ path\n" +
                            urls.joinToString("\n")
                    }
                }
            }
        }
        open()
    }

    override fun onStop() {
        player?.let {
            it.setEventListener(null)
            it.stop()
            it.detachViews()
            it.release()
        }
        player = null
        vlc?.release()
        vlc = null
        connectivity().bindProcessToNetwork(null)
        super.onStop()
    }
}
