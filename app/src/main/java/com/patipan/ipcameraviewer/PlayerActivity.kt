package com.patipan.ipcameraviewer

import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout

class PlayerActivity : AppCompatActivity() {
    private lateinit var video: VLCVideoLayout
    private lateinit var info: TextView
    private var vlc: LibVLC? = null
    private var player: MediaPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        video = VLCVideoLayout(this)
        info = TextView(this).apply {
            setTextColor(0xFFFFFFFF.toInt())
            setTextIsSelectable(true)
        }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF000000.toInt())
            addView(info)
            addView(video, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        page.padForSystemBars(dp(8))
        setContentView(page)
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

        var index = 0
        fun open() {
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
                    if (event.voutCount > 0) info.text = "กำลังเล่น\n${urls[index]}"
                MediaPlayer.Event.EncounteredError, MediaPlayer.Event.EndReached -> video.post {
                    if (player !== current) return@post
                    if (index < urls.lastIndex) {
                        index++
                        current.stop()
                        open()
                    } else {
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
