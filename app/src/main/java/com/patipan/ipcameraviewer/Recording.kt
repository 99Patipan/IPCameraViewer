package com.patipan.ipcameraviewer

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import java.io.File
import kotlin.concurrent.thread

/** Moves finished clips to Movies/IPCameraViewer (Android 10+). Older phones keep the app folder. */
fun saveClips(context: Context, dir: File) {
    val app = context.applicationContext
    thread {
        val clips = dir.listFiles().orEmpty().filter { it.length() > 0 }
        val message = if (clips.isEmpty()) {
            "อัดไม่สำเร็จ ไม่มีไฟล์วิดีโอ"
        } else if (Build.VERSION.SDK_INT < 29) {
            "บันทึกที่ ${dir.absolutePath}"
        } else {
            try {
                clips.forEach { copyToGallery(app, it) }
                dir.delete()
                "บันทึกลงแกลเลอรีแล้ว (Movies/IPCameraViewer)"
            } catch (e: Exception) {
                "ย้ายเข้าแกลเลอรีไม่ได้ ไฟล์อยู่ที่ ${dir.absolutePath}"
            }
        }
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(app, message, Toast.LENGTH_LONG).show()
        }
    }
}

@androidx.annotation.RequiresApi(29)
private fun copyToGallery(context: Context, clip: File) {
    val type = when (clip.extension.lowercase()) {
        "ts" -> "video/mp2t"
        "avi" -> "video/avi"
        "mkv" -> "video/x-matroska"
        else -> "video/mp4"
    }
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, clip.name)
        put(MediaStore.MediaColumns.MIME_TYPE, type)
        put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/IPCameraViewer")
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val target = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        ?: error("MediaStore insert failed")
    try {
        resolver.openOutputStream(target)!!.use { out -> clip.inputStream().use { it.copyTo(out) } }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(target, values, null, null)
    } catch (e: Exception) {
        resolver.delete(target, null, null)
        throw e
    }
    clip.delete()
}
