package com.filmr.tv.core.qr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.LinkProperties
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.Inet4Address
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.Executors

object QrCodeGenerator {
    fun generate(content: String, size: Int = 512): Bitmap? = runCatching {
        val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        for (x in 0 until size) {
            for (y in 0 until size) {
                bmp.setPixel(x, y, if (bitMatrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
        bmp
    }.getOrNull()
}

object DeviceIpAddress {
    fun get(context: Context): String? = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val network = cm.activeNetwork ?: return null
        val props: LinkProperties = cm.getLinkProperties(network) ?: return null
        props.linkAddresses
            .map { it.address }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    }.getOrNull()
}

/**
 * Lightweight local HTTP server allowing the user to paste CloudStream/Stremio repository URLs
 * from their phone browser directly to the Android TV screen via QR code!
 */
class RepositoryConfigServer private constructor(
    private val serverSocket: ServerSocket,
    private val currentRepositoriesProvider: () -> List<RepositoryInfo>,
    private val onChangeProposed: (PendingRepoChange) -> Unit
) {
    data class RepositoryInfo(val url: String, val name: String, val description: String)
    data class PendingRepoChange(val id: String, val proposedUrls: List<String>)

    val listeningPort: Int get() = serverSocket.localPort
    @Volatile private var running = true
    private val executor = Executors.newCachedThreadPool()

    init {
        executor.execute {
            while (running && !serverSocket.isClosed) {
                try {
                    val client = serverSocket.accept()
                    executor.execute { handleClient(client) }
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val writer = PrintWriter(s.getOutputStream(), true)
            val requestLine = reader.readLine() ?: return
            var contentLength = 0
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                }
            }

            if (requestLine.startsWith("POST /apply")) {
                val bodyChars = CharArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val r = reader.read(bodyChars, read, contentLength - read)
                    if (r <= 0) break
                    read += r
                }
                val rawBody = String(bodyChars, 0, read)
                val urls = java.net.URLDecoder.decode(rawBody.substringAfter("urls=", ""), "UTF-8")
                    .lines()
                    .map { it.trim() }
                    .filter { it.isNotBlank() }

                onChangeProposed(PendingRepoChange(UUID.randomUUID().toString(), urls))
                respondHtml(writer, "<h2>تم إرسال الإضافات إلى التلفاز! يرجى التأكيد على شاشة التلفاز.</h2>")
            } else {
                val current = currentRepositoriesProvider().joinToString("
") { it.url }
                val html = """
                    <!DOCTYPE html>
                    <html dir="rtl" lang="ar">
                    <head><meta name="viewport" content="width=device-width,initial-scale=1">
                    <title>Filmr TV - إدارة الإضافات</title>
                    <style>
                      body{background:#090B10;color:#F8FAFC;font-family:sans-serif;padding:20px}
                      textarea{width:100%;height:180px;background:#131722;color:#fff;border:1px solid #38BDF8;border-radius:10px;padding:12px}
                      button{background:#00E5FF;color:#000;border:none;padding:14px 24px;border-radius:99px;font-weight:bold;margin-top:12px;width:100%}
                    </style></head>
                    <body>
                      <h2>إدارة مستودعات CloudStream & Stremio</h2>
                      <p>ضع روابط المستودعات (رابط في كل سطر):</p>
                      <form method="POST" action="/apply">
                        <textarea name="urls">$current</textarea>
                        <button type="submit">إرسال للتلفاز</button>
                      </form>
                    </body></html>
                """.trimIndent()
                respondHtml(writer, html)
            }
        }
    }

    private fun respondHtml(writer: PrintWriter, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        writer.print("HTTP/1.1 200 OK
Content-Type: text/html; charset=utf-8
Content-Length: ${bytes.size}

")
        writer.flush()
        writer.print(html)
        writer.flush()
    }

    fun confirmChange(changeId: String) = Unit
    fun rejectChange(changeId: String) = Unit

    fun stop() {
        running = false
        runCatching { serverSocket.close() }
        executor.shutdownNow()
    }

    companion object {
        fun startOnAvailablePort(
            currentRepositoriesProvider: () -> List<RepositoryInfo>,
            onChangeProposed: (PendingRepoChange) -> Unit
        ): RepositoryConfigServer? {
            for (port in listOf(8989, 8990, 9091, 0)) {
                val socket = runCatching { ServerSocket(port) }.getOrNull() ?: continue
                return RepositoryConfigServer(socket, currentRepositoriesProvider, onChangeProposed)
            }
            return null
        }
    }
}
