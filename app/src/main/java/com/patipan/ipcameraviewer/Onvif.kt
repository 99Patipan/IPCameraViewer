package com.patipan.ipcameraviewer

import android.net.Network
import android.net.Uri
import android.util.Base64
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.xml.parsers.DocumentBuilderFactory

/** Minimal ONVIF client: asks the camera for the RTSP URL of its first media profile. */
class Onvif(
    private val network: Network,
    private val address: String,
    private val user: String,
    private val password: String
) {
    private var clockOffset = 0L

    fun streamUri(): Uri {
        val device = "http://$address/onvif/device_service"
        val tds = "http://www.onvif.org/ver10/device/wsdl"
        val trt = "http://www.onvif.org/ver10/media/wsdl"

        // The login digest includes a timestamp, so follow the camera's clock.
        runCatching {
            val reply = call(device, "<GetSystemDateAndTime xmlns=\"$tds\"/>", auth = false)
            val utc = reply.first("UTCDateTime")!!
            fun number(name: String) =
                utc.getElementsByTagNameNS("*", name).item(0).textContent.trim().toInt()
            val camera = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            camera.set(number("Year"), number("Month") - 1, number("Day"),
                number("Hour"), number("Minute"), number("Second"))
            clockOffset = camera.timeInMillis - System.currentTimeMillis()
        }

        val media = runCatching {
            val reply = call(device,
                "<GetCapabilities xmlns=\"$tds\"><Category>Media</Category></GetCapabilities>")
            local(reply.first("XAddr")!!.textContent.trim())
        }.getOrDefault("http://$address/onvif/media_service")

        val token = call(media, "<GetProfiles xmlns=\"$trt\"/>")
            .first("Profiles")?.getAttribute("token")
            ?: error("กล้องไม่ส่งรายการวิดีโอมา")

        val reply = call(media,
            "<GetStreamUri xmlns=\"$trt\"><StreamSetup>" +
                "<Stream xmlns=\"http://www.onvif.org/ver10/schema\">RTP-Unicast</Stream>" +
                "<Transport xmlns=\"http://www.onvif.org/ver10/schema\">" +
                "<Protocol>RTSP</Protocol></Transport></StreamSetup>" +
                "<ProfileToken>${escape(token)}</ProfileToken></GetStreamUri>")
        val uri = Uri.parse(reply.first("Uri")?.textContent?.trim()
            ?: error("กล้องไม่ส่ง URL วิดีโอมา"))

        // Keep the camera's port and path, but use the address the person typed.
        val host = address.substringBefore(':')
        val port = if (uri.port > 0) uri.port else 554
        val login = if (user.isEmpty()) "" else "${Uri.encode(user)}:${Uri.encode(password)}@"
        return uri.buildUpon().encodedAuthority("$login$host:$port").build()
    }

    private fun local(url: String) =
        Uri.parse(url).buildUpon().encodedAuthority(address).build().toString()

    private fun Document.first(name: String) =
        getElementsByTagNameNS("*", name).item(0) as Element?

    private fun escape(s: String) =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun security(): String {
        val nonce = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        val created = format.format(Date(System.currentTimeMillis() + clockOffset))
        val digest = MessageDigest.getInstance("SHA-1")
            .digest(nonce + created.toByteArray() + password.toByteArray())
        fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val wsse = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-"
        return "<s:Header><Security xmlns=\"${wsse}wssecurity-secext-1.0.xsd\"><UsernameToken>" +
            "<Username>${escape(user)}</Username>" +
            "<Password Type=\"${wsse}username-token-profile-1.0#PasswordDigest\">${b64(digest)}</Password>" +
            "<Nonce>${b64(nonce)}</Nonce>" +
            "<Created xmlns=\"${wsse}wssecurity-utility-1.0.xsd\">$created</Created>" +
            "</UsernameToken></Security></s:Header>"
    }

    private fun call(url: String, body: String, auth: Boolean = true): Document {
        val envelope = "<s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\">" +
            (if (auth && user.isNotEmpty()) security() else "") +
            "<s:Body>$body</s:Body></s:Envelope>"
        val http = network.openConnection(URL(url)) as HttpURLConnection
        try {
            http.connectTimeout = 5000
            http.readTimeout = 5000
            http.doOutput = true
            http.setRequestProperty("Content-Type", "application/soap+xml; charset=utf-8")
            http.outputStream.use { it.write(envelope.toByteArray()) }
            val code = http.responseCode
            if (code != 200) error("ONVIF ตอบ HTTP $code ตรวจชื่อผู้ใช้และรหัสผ่าน")
            val factory = DocumentBuilderFactory.newInstance()
            factory.isNamespaceAware = true
            return http.inputStream.use { factory.newDocumentBuilder().parse(it) }
        } finally {
            http.disconnect()
        }
    }
}
