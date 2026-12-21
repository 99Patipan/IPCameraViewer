package com.patipan.ipcameraviewer

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ScanState(
    val scanning: Boolean = false,
    val status: String = "พร้อมค้นหา",
    val found: List<RtspEndpoint> = emptyList()
)

class ScanViewModel(app: Application) : AndroidViewModel(app) {
    private val mutable = MutableStateFlow(ScanState())
    val state = mutable.asStateFlow()
    private var job: Job? = null

    fun toggle() {
        if (mutable.value.scanning) {
            job?.cancel()
            mutable.value = ScanState(status = "ยกเลิกแล้ว")
            return
        }
        mutable.value = ScanState(scanning = true, status = "กำลังค้นหา…")
        job = viewModelScope.launch {
            val current = coroutineContext[Job]!!
            try {
                val found = LanScanner.scan(getApplication()) { done, total ->
                    if (current.isActive) mutable.update {
                        it.copy(status = "กำลังค้นหา… $done/$total")
                    }
                }
                mutable.value = ScanState(status = "พบ ${found.size} จุดบริการ RTSP", found = found)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutable.value = ScanState(status = e.message ?: "ค้นหาไม่สำเร็จ")
            }
        }
    }
}
