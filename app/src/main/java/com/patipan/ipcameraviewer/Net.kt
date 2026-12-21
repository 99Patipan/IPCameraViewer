package com.patipan.ipcameraviewer

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** Wi-Fi network, even when it has no internet and mobile data is the default. */
@Suppress("DEPRECATION")
fun ConnectivityManager.wifiNetwork(): Network? = allNetworks.firstOrNull {
    val caps = getNetworkCapabilities(it)
    caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
        !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
}

fun Context.connectivity() = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

fun View.padForSystemBars(base: Int) {
    ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
        val b = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or
                WindowInsetsCompat.Type.ime()
        )
        v.setPadding(base + b.left, base + b.top, base + b.right, base + b.bottom)
        insets
    }
}
