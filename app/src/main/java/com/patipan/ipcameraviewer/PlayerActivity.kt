package com.patipan.ipcameraviewer

import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.TextureView
import android.view.ViewGroup
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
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
import java.io.File

class PlayerActivity : AppCompatActivity() {
    private lateinit var video: VLCVideoLayout
    private lateinit var info: TextView
    private var vlc: LibVLC? = null
    private var player: MediaPlayer? = null
    private var fill = true
    private lateinit var recordButton: Button
    private var recordDir: File? = null
    private lateinit var motionButton: Button
    private val detector = MotionDetector()
    private val ticker = Handler(Looper.getMainLooper())
    private var motionOn = false
    private var autoRecording = false
    private var lastMotion = 0L
    private var clipStart = 0L
    private var reconnect: (() -> Unit)? = null
    private val link = Handler(Looper.getMainLooper())

    private val watch = object : Runnable {
        override fun run() {
            checkMotion()
            ticker.postDelayed(this, 500)
        }
    }

    private fun findTexture(view: View): TextureView? {
        if (view is TextureView) return view
        if (view !is ViewGroup) return null
        for (i in 0 until view.childCount) findTexture(view.getChildAt(i))?.let { return it }
        return null
    }

    private fun checkMotion() {
        val now = SystemClock.elapsedRealtime()
        // recordButton is enabled only while the picture is playing.
        val frame = if (recordButton.isEnabled) findTexture(video)?.getBitmap(96, 54) else null
        if (frame == null) detector.reset()
        else {
            if (detector.moved(frame)) {
                lastMotion = now
                val space = (getExternalFilesDir(null) ?: filesDir).usableSpace
                if (recordDir == null && space > 500_000_000L) {
                    startRecording()
                    autoRecording = recordDir != null
                    clipStart = now
                }
            }
            frame.recycle()
        }
        // Stop after 10 quiet seconds, and split long activity into 60-second clips.
        if (autoRecording && (now - lastMotion > 10_000 || now - clipStart > 60_000)) {
            finishRecording()
        }
    }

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
        recordButton = Button(this).apply {
            text = "● อัดวิดีโอ"
            isEnabled = false
            setOnClickListener { if (recordDir == null) startRecording() else finishRecording() }
        }
        motionButton = Button(this).apply {
            text = "ตรวจจับ: ปิด"
            setOnClickListener {
                motionOn = !motionOn
                text = if (motionOn) "ตรวจจับ: เปิด" else "ตรวจจับ: ปิด"
                ticker.removeCallbacks(watch)
                detector.reset()
                if (motionOn) ticker.post(watch)
                else if (autoRecording) finishRecording()
            }
        }
        page.addView(motionButton, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START)
            .apply { setMargins(dp(24), dp(24), dp(24), dp(24)) })
        page.addView(recordButton, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END)
            .apply { setMargins(dp(24), dp(24), dp(24), dp(24)) })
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

    private fun startRecording() {
        val current = player ?: return
        val dir = File(getExternalFilesDir(null) ?: filesDir, "rec/${System.currentTimeMillis()}")
        if (dir.mkdirs() && current.record(dir.absolutePath)) {
            recordDir = dir
            recordButton.text = "■ หยุดอัด"
        } else {
            Toast.makeText(this, "เริ่มอัดไม่ได้", Toast.LENGTH_SHORT).show()
        }
    }

    private fun finishRecording(reload: Boolean = true) {
        val dir = recordDir ?: return
        recordDir = null
        autoRecording = false
        recordButton.text = "● อัดวิดีโอ"
        player?.record(null)
        // A second recording on the same connection produced no file, so reconnect each time.
        if (reload) {
            recordButton.isEnabled = false
            detector.reset()
            val current = player
            ticker.postDelayed({ if (current != null && player === current) reconnect?.invoke() }, 500)
        }
        // Give libVLC a moment to close the file before copying it.
        val app = applicationContext
        Handler(Looper.getMainLooper()).postDelayed({ saveClips(app, dir) }, 1500)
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
        current.attachViews(video, null, false, true)
        applyScale()

        var index = 0
        var played = false
        var waiting = false
        var failures = 0
        var lastProgress = SystemClock.elapsedRealtime()
        fun open() {
            lastProgress = SystemClock.elapsedRealtime()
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
        // Retry after 2, 4, 6 ... up to 15 seconds until the picture returns.
        fun retryLater() {
            if (waiting) return
            waiting = true
            finishRecording(false)
            recordButton.isEnabled = false
            info.visibility = View.VISIBLE
            info.text = "สัญญาณหลุด กำลังต่อใหม่…"
            failures++
            link.postDelayed({
                waiting = false
                current.stop()
                // Wi-Fi gets a new Network object after it reconnects.
                connectivity().bindProcessToNetwork(connectivity().wifiNetwork())
                open()
            }, minOf(2_000L * failures, 15_000L))
        }
        // A dropped link can freeze the picture without any error event.
        val watchdog = object : Runnable {
            override fun run() {
                if (played && !waiting && SystemClock.elapsedRealtime() - lastProgress > 12_000) {
                    retryLater()
                }
                link.postDelayed(this, 2_000)
            }
        }
        current.setEventListener { event ->
            when (event.type) {
                MediaPlayer.Event.Vout ->
                    if (event.voutCount > 0) {
                        played = true
                        failures = 0
                        lastProgress = SystemClock.elapsedRealtime()
                        info.visibility = View.GONE
                        recordButton.isEnabled = true
                        applyScale()
                        // Prefill the address that worked next time (no password in it).
                        getSharedPreferences("MainActivity", MODE_PRIVATE).edit()
                            .putString("address", urls[index].toString()).apply()
                    }
                MediaPlayer.Event.TimeChanged -> lastProgress = SystemClock.elapsedRealtime()
                MediaPlayer.Event.EncounteredError, MediaPlayer.Event.EndReached -> video.post {
                    if (player !== current) return@post
                    finishRecording(false)
                    recordButton.isEnabled = false
                    if (played) {
                        retryLater()
                    } else if (index < urls.lastIndex) {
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
            Unit // keeps the when above a statement
        }
        reconnect = {
            current.stop()
            open()
        }
        open()
        link.postDelayed(watchdog, 2_000)
        if (motionOn) ticker.post(watch)
    }

    override fun onStop() {
        link.removeCallbacksAndMessages(null)
        ticker.removeCallbacks(watch)
        detector.reset()
        finishRecording(false)
        recordButton.isEnabled = false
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
