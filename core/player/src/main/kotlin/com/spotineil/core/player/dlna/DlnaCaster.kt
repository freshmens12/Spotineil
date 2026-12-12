package com.spotineil.core.player.dlna

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How screens in other modules reach the caster (the app's widget entry point pattern). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface DlnaEntryPoint {
    fun caster(): DlnaCaster
}

fun Context.dlnaCaster(): DlnaCaster =
    EntryPointAccessors.fromApplication(applicationContext, DlnaEntryPoint::class.java).caster()

/**
 * Plays a downloaded/on-device song on a DLNA renderer (most smart TVs and network speakers):
 * this phone serves the file over its own little HTTP server on the home network (with Range
 * support, so the renderer can seek), then tells the renderer to play that address with the
 * usual UPnP AVTransport actions. YouTube streams cannot be cast this way — their addresses
 * only resolve on this phone — so only local files are castable.
 */
@Singleton
class DlnaCaster @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _devices = MutableStateFlow<List<DlnaDevice>>(emptyList())
    val devices: StateFlow<List<DlnaDevice>> = _devices.asStateFlow()

    private val _casting = MutableStateFlow<DlnaDevice?>(null)
    val casting: StateFlow<DlnaDevice?> = _casting.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private data class CastFile(val uri: Uri, val name: String, val mime: String, val sizeBytes: Long)

    @Volatile private var currentFile: CastFile? = null
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var serverPort = 0

    /** Looks for renderers on this network. */
    suspend fun scan() {
        if (_scanning.value) return
        _scanning.value = true
        try {
            _devices.value = DlnaDiscovery.discover(context)
        } finally {
            _scanning.value = false
        }
    }

    /**
     * Plays [uri] on [device]. False when the file cannot be served (no size/type, no LAN
     * address) or the renderer refuses. The local player is left to its owner: the caller
     * pauses it, as a cast normally takes over the sound.
     */
    suspend fun cast(device: DlnaDevice, uri: Uri, title: String, durationMs: Long): Boolean = withContext(Dispatchers.IO) {
        val file = resolveFile(uri, title) ?: return@withContext false
        val ip = localIpv4() ?: return@withContext false
        val port = ensureServer(ip) ?: return@withContext false
        currentFile = file
        val mediaUrl = "http://$ip:$port/media"
        val metadata = didl(title.ifBlank { file.name }, file.mime, mediaUrl, durationMs)
        if (!soap(device.controlUrl, "SetAVTransportURI",
                "<CurrentURI>${escapeXml(mediaUrl)}</CurrentURI>" +
                    "<CurrentURIMetaData>${escapeXml(metadata)}</CurrentURIMetaData>")) {
            return@withContext false
        }
        if (!soap(device.controlUrl, "Play", "<Speed>1</Speed>")) return@withContext false
        _casting.value = device
        true
    }

    /** Stops the renderer and forgets the file (the little server stays up for the next cast). */
    suspend fun stop() = withContext(Dispatchers.IO) {
        _casting.value?.let { soap(it.controlUrl, "Stop", "<Speed>1</Speed>") }
        _casting.value = null
        currentFile = null
    }

    private fun resolveFile(uri: Uri, title: String): CastFile? {
        val resolver: ContentResolver = context.contentResolver
        var name = title
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    if (name.isBlank()) name = c.getString(0).orEmpty()
                    if (c.getColumnCount() > 1 && !c.isNull(1)) size = c.getLong(1)
                }
            }
        }
        val mime = runCatching { resolver.getType(uri) }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: mimeFromExtension(name)
            ?: return null
        if (size <= 0L) {
            size = runCatching {
                resolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
            }.getOrDefault(-1L)
        }
        if (size <= 0L) return null
        return CastFile(uri = uri, name = name.ifBlank { uri.lastPathSegment ?: "audio" }, mime = mime, sizeBytes = size)
    }

    private fun mimeFromExtension(name: String): String? = when (name.substringAfterLast('.', "").lowercase()) {
        "mp3" -> "audio/mpeg"
        "m4a", "aac" -> "audio/x-m4a"
        "opus" -> "audio/opus"
        "ogg" -> "audio/ogg"
        "wav" -> "audio/wav"
        "flac" -> "audio/flac"
        "webm" -> "audio/webm"
        "mp4" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        else -> null
    }

    private fun ensureServer(ip: String): Int? {
        synchronized(this) {
            serverSocket?.takeIf { !it.isClosed }?.let { return serverPort }
            val socket = runCatching { ServerSocket(0, 50, InetAddress.getByName(ip)) }.getOrNull() ?: return null
            serverSocket = socket
            serverPort = socket.localPort
            scope.launch { serveLoop(socket) }
            return serverPort
        }
    }

    private fun serveLoop(socket: ServerSocket) {
        while (!socket.isClosed) {
            val client = runCatching { socket.accept() }.getOrNull() ?: break
            scope.launch { handleClient(client) }
        }
    }

    private fun handleClient(client: java.net.Socket) {
        client.use { sock ->
            sock.soTimeout = 15_000 // a device that connects and goes quiet must not hold a thread forever
            val reader = sock.getInputStream().bufferedReader()
            val requestLine = reader.readLine() ?: return
            var rangeStart = 0L
            var rangeEnd = -1L
            var line: String?
            var lines = 0
            while (reader.readLine().also { line = it } != null && line!!.isNotEmpty() && lines++ < 50) {
                val header = line!!
                if (header.startsWith("Range:", ignoreCase = true)) {
                    val spec = header.substringAfter(':').trim().removePrefix("bytes=").trim()
                    val parts = spec.split('-', limit = 2)
                    rangeStart = parts.getOrNull(0)?.toLongOrNull() ?: 0L
                    rangeEnd = parts.getOrNull(1)?.toLongOrNull() ?: -1L
                }
            }
            val file = currentFile
            val out = sock.getOutputStream().buffered()
            if (file == null || !requestLine.startsWith("GET ")) {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".encodeToByteArray())
                out.flush()
                return
            }
            val total = file.sizeBytes
            val start = rangeStart.coerceIn(0L, total)
            val end = if (rangeEnd < 0) total - 1 else rangeEnd.coerceAtMost(total - 1)
            val length = (end - start + 1).coerceAtLeast(0L)
            val partial = rangeStart > 0 || rangeEnd >= 0
            val head = buildString {
                append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                append("Content-Type: ${file.mime}\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Content-Length: $length\r\n")
                append("contentFeatures.dlna.org: DLNA.ORG_OP=01;CI=0;ARM=0\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(head.encodeToByteArray())
            val input: InputStream = context.contentResolver.openInputStream(file.uri) ?: return
            input.use { stream ->
                var skipped = start
                while (skipped > 0) {
                    val n = stream.skip(skipped)
                    if (n > 0) skipped -= n else break
                }
                stream.copyLimited(out, length)
            }
            out.flush()
        }
    }

    private fun InputStream.copyLimited(out: java.io.OutputStream, limit: Long) {
        val buffer = ByteArray(64 * 1024)
        var remaining = limit
        while (remaining > 0) {
            val n = read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (n < 0) break
            out.write(buffer, 0, n)
            remaining -= n
        }
    }

    private fun soap(controlUrl: String, action: String, argsXml: String): Boolean = runCatching {
        val body = """<?xml version="1.0" encoding="utf-8"?>""" +
            """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">""" +
            """<s:Body><u:$action xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">""" +
            "<InstanceID>0</InstanceID>$argsXml</u:$action></s:Body></s:Envelope>"
        val conn = (URL(controlUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 5_000
            readTimeout = 10_000
            setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
            setRequestProperty("SOAPAction", "\"urn:schemas-upnp-org:service:AVTransport:1#$action\"")
        }
        conn.outputStream.use { it.write(body.encodeToByteArray()) }
        val code = conn.responseCode
        val text = runCatching {
            (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }
        }.getOrNull().orEmpty()
        val errorCode = Regex("<errorCode>(\\d+)</errorCode>").find(text)?.groupValues?.get(1)?.toIntOrNull()
        code in 200..299 && (errorCode == null || errorCode == 0)
    }.getOrDefault(false)

    private fun didl(title: String, mime: String, url: String, durationMs: Long): String {
        val duration = if (durationMs > 0) {
            val totalSec = durationMs / 1000
            "<upnp:duration>%d:%02d:%02d</upnp:duration>".format(totalSec / 3600, (totalSec % 3600) / 60, totalSec % 60)
        } else {
            ""
        }
        return """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">""" +
            """<item id="1" parentID="0" restricted="1">""" +
            "<dc:title>${escapeXml(title)}</dc:title>$duration" +
            "<upnp:class>object.item.audioItem.musicTrack</upnp:class>" +
            "<res protocolInfo=\"http-get:*:${escapeXml(mime)}:*\">${escapeXml(url)}</res>" +
            "</item></DIDL-Lite>"
    }

    private fun localIpv4(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress && !it.isLoopbackAddress }
            ?.hostAddress
    }.getOrNull()
}
