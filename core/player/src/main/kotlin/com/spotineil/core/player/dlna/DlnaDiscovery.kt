package com.spotineil.core.player.dlna

import android.content.Context
import android.net.wifi.WifiManager
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One DLNA media renderer on the home network (a TV or speaker that can be played to). */
data class DlnaDevice(
    val name: String,
    val udn: String,
    val descriptionUrl: String,
    val controlUrl: String,
)

/**
 * Finds DLNA media renderers by SSDP: one multicast search, then each answer's device
 * description is read for its name and AVTransport control address. Pure parsing helpers are
 * separated so they can be unit-tested without a network.
 */
object DlnaDiscovery {

    private const val SEARCH_TARGET = "urn:schemas-upnp-org:device:MediaRenderer:1"
    private const val SSDP_ADDRESS = "239.255.255.250"
    private const val SSDP_PORT = 1900

    suspend fun discover(context: Context, timeoutMs: Long = 3_500): List<DlnaDevice> = withContext(Dispatchers.IO) {
        val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
        val lock = runCatching {
            wifi?.createMulticastLock("spotineil-dlna")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()
        try {
            val locations = linkedSetOf<String>()
            runCatching {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    val message = "M-SEARCH * HTTP/1.1\r\n" +
                        "HOST: $SSDP_ADDRESS:$SSDP_PORT\r\n" +
                        "MAN: \"ssdp:discover\"\r\n" +
                        "MX: 2\r\n" +
                        "ST: $SEARCH_TARGET\r\n\r\n"
                    val packet = DatagramPacket(
                        message.encodeToByteArray(),
                        message.length,
                        InetAddress.getByName(SSDP_ADDRESS),
                        SSDP_PORT,
                    )
                    socket.send(packet)
                    socket.soTimeout = 400
                    val deadline = System.currentTimeMillis() + timeoutMs
                    val buffer = ByteArray(8192)
                    while (System.currentTimeMillis() < deadline) {
                        try {
                            val response = DatagramPacket(buffer, buffer.size)
                            socket.receive(response)
                            val text = String(response.data, 0, response.length, Charsets.UTF_8)
                            parseSsdpHeaders(text)["location"]?.let { locations += it }
                        } catch (_: SocketTimeoutException) {
                            // keep waiting until the deadline
                        }
                    }
                }
            }
            locations.mapNotNull { url ->
                val xml = runCatching {
                    (URL(url).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 3_000
                        readTimeout = 3_000
                    }.inputStream.bufferedReader().use { it.readText() }
                }.getOrNull() ?: return@mapNotNull null
                parseDeviceDescription(xml, url)
            }.distinctBy { it.udn }
        } finally {
            runCatching { lock?.release() }
        }
    }
}

/** SSDP response headers as lowercase keys (continuation lines are not expected here). */
internal fun parseSsdpHeaders(text: String): Map<String, String> =
    text.lineSequence().mapNotNull { line ->
        val colon = line.indexOf(':')
        if (colon <= 0) null else line.substring(0, colon).trim().lowercase() to line.substring(colon + 1).trim()
    }.toMap()

/** The renderer in a UPnP device description: name, UDN and AVTransport control address. */
internal fun parseDeviceDescription(xml: String, descriptionUrl: String): DlnaDevice? {
    val name = tagValue(xml, "friendlyName")?.let(::unescapeXml)?.takeIf { it.isNotBlank() } ?: return null
    val udn = tagValue(xml, "UDN") ?: descriptionUrl
    val service = Regex("(?s)<service>(.*?)</service>").findAll(xml)
        .firstOrNull { tagValue(it.groupValues[1], "serviceType")?.contains("AVTransport") == true }
        ?: return null
    val control = tagValue(service.groupValues[1], "controlURL")?.let(::unescapeXml) ?: return null
    val controlUrl = runCatching { URI(descriptionUrl).resolve(control).toString() }.getOrNull() ?: return null
    return DlnaDevice(name = name, udn = udn, descriptionUrl = descriptionUrl, controlUrl = controlUrl)
}

private fun tagValue(xml: String, tag: String): String? =
    Regex("(?s)<$tag>(.*?)</$tag>").find(xml)?.groupValues?.get(1)?.trim()

internal fun unescapeXml(text: String): String = text
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&apos;", "'")
    .replace("&#39;", "'")
    .replace("&amp;", "&")

/** Escapes text for embedding in SOAP/DIDL-Lite XML. */
internal fun escapeXml(text: String): String = text
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
    .replace("'", "&apos;")
