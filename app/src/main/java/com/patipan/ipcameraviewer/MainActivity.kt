package com.patipan.ipcameraviewer

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {
    private val model: ScanViewModel by viewModels()

    private fun toast(message: String) =
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFFF7F8FA.toInt())
        }
        fun label(value: String, size: Float) = TextView(this).apply {
            text = value
            textSize = size
            setPadding(0, dp(8), 0, dp(8))
            page.addView(this)
        }
        fun field(id: Int, label: String, type: Int) = EditText(this).apply {
            this.id = id
            hint = label
            inputType = type
            page.addView(this)
        }
        fun button(label: String, action: () -> Unit) = Button(this).apply {
            text = label
            setOnClickListener { action() }
            page.addView(this)
        }

        label("IP Camera Viewer", 26f)
        val uriType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        val url = field(1, "IP:พอร์ต ONVIF หรือ rtsp://...", uriType)
        val user = field(2, "ชื่อผู้ใช้ (ถ้ามี)", uriType)
        val password = field(3, "รหัสผ่าน (ถ้ามี)",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val saved = getPreferences(MODE_PRIVATE)
        url.setText(saved.getString("address", ""))
        user.setText(saved.getString("user", ""))
        // A missing or unreadable saved password just leaves the field empty.
        runCatching { saved.getString("secret", null)?.let { password.setText(SecretBox.open(it)) } }
        fun play(uri: Uri) =
            startActivity(Intent(this, PlayerActivity::class.java).setData(uri))

        button("ดูภาพสด") {
            val input = url.text.toString().trim()
            val name = user.text.toString().trim()
            val secret = password.text.toString()
            saved.edit().putString("address", input).putString("user", name).apply()
            runCatching { saved.edit().putString("secret", SecretBox.seal(secret)).apply() }
                .onFailure { toast("บันทึกรหัสผ่านไม่ได้") }
            if (input.startsWith("rtsp://")) {
                val uri = Uri.parse(input)
                val authority = uri.encodedAuthority.orEmpty()
                play(if (name.isEmpty()) uri else uri.buildUpon().encodedAuthority(
                    Uri.encode(name) + ":" + Uri.encode(secret) +
                        "@" + authority.substringAfterLast('@')
                ).build())
            } else {
                val wifi = connectivity().wifiNetwork()
                if (input.isEmpty() || wifi == null) {
                    toast("กรอก IP:พอร์ต และเชื่อมต่อ Wi-Fi")
                } else {
                    toast("กำลังเชื่อมต่อกล้อง…")
                    lifecycleScope.launch {
                        try {
                            play(withContext(Dispatchers.IO) {
                                Onvif(wifi, input, name, secret).streamUri()
                            })
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            toast("เชื่อมต่อไม่ได้: ${e.message}")
                        }
                    }
                }
            }
        }
        button("ลบข้อมูลกล้องที่บันทึก") {
            saved.edit().clear().apply()
            listOf(url, user, password).forEach { it.setText("") }
            toast("ลบแล้ว")
        }
        val scan = button("") { model.toggle() }
        val status = label("", 15f)
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(results)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(0xFFF7F8FA.toInt())
            clipToPadding = false
            addView(page)
        }
        scroll.padForSystemBars(dp(16))
        setContentView(scroll)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    status.text = state.status
                    scan.text = if (state.scanning) "ยกเลิกการค้นหา" else "ค้นหากล้องในเครือข่าย"
                    results.removeAllViews()
                    state.found.forEach { found ->
                        results.addView(Button(this@MainActivity).apply {
                            isAllCaps = false
                            text = "${found.ip}:${found.port}"
                            setOnClickListener {
                                url.setText("rtsp://${found.ip}:${found.port}/")
                                Toast.makeText(context, "เติม path ของกล้อง แล้วกดดูภาพสด",
                                    Toast.LENGTH_LONG).show()
                                scroll.smoothScrollTo(0, 0)
                            }
                        })
                    }
                }
            }
        }
    }
}
