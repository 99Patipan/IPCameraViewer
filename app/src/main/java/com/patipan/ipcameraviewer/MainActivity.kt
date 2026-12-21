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
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private val model: ScanViewModel by viewModels()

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
        val url = field(1, "rtsp://192.168.1.10:554/path", uriType)
        val user = field(2, "ชื่อผู้ใช้ (ถ้ามี)", uriType)
        val password = field(3, "รหัสผ่าน (ถ้ามี)",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        button("ดูภาพสด") {
            val uri = Uri.parse(url.text.toString().trim())
            val authority = uri.encodedAuthority
            if (uri.scheme != "rtsp" || authority.isNullOrEmpty()) {
                Toast.makeText(this, "URL ต้องขึ้นต้นด้วย rtsp://", Toast.LENGTH_SHORT).show()
            } else {
                val name = user.text.toString()
                val full = if (name.isEmpty()) uri else uri.buildUpon().encodedAuthority(
                    Uri.encode(name) + ":" + Uri.encode(password.text.toString()) +
                        "@" + authority.substringAfterLast('@')
                ).build()
                startActivity(Intent(this, PlayerActivity::class.java).setData(full))
            }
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
