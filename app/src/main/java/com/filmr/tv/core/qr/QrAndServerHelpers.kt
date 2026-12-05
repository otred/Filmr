package com.filmr.tv.core.qr
import android.content.Context
import android.graphics.*
import android.net.ConnectivityManager
import com.google.zxing.*
import com.google.zxing.qrcode.QRCodeWriter
import java.io.*
import java.net.*
import java.util.UUID
import java.util.concurrent.Executors
object QrCodeGenerator {
 fun generate(c: String, s: Int = 512): Bitmap? = runCatching {
  val m = QRCodeWriter().encode(c, BarcodeFormat.QR_CODE, s, s)
  Bitmap.createBitmap(s, s, Bitmap.Config.RGB_565).apply {
   for (x in 0 until s) for (y in 0 until s)
    setPixel(x, y, if (m[x, y]) Color.BLACK else Color.WHITE)
  }
 }.getOrNull()
}
object DeviceIpAddress {
 fun get(ctx: Context): String? = runCatching {
  val cm = ctx.getSystemService(ConnectivityManager::class.java)
  val lp = cm?.getLinkProperties(cm.activeNetwork ?: return null)
  lp?.linkAddresses?.map { it.address }
   ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
   ?.hostAddress
 }.getOrNull()
}
class RepositoryConfigServer(
 private val ss: ServerSocket,
 private val onProposed: (PendingRepoChange) -> Unit
) {
 data class RepositoryInfo(val url: String, val name: String, val description: String)
 data class PendingRepoChange(val id: String, val proposedUrls: List<String>)
 val listeningPort: Int get() = ss.localPort
 private val exec = Executors.newSingleThreadExecutor()
 init {
  exec.execute {
   while (!ss.isClosed) runCatching {
    ss.accept().use { s ->
     val out = PrintWriter(s.getOutputStream(), true)
     val h = "<form method='POST'><textarea name='u'></textarea><button>OK</button></form>"
     out.print("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: ${h.length}\r\n\r\n$h")
     out.flush()
    }
   }
  }
 }
 fun confirmChange(id: String) = Unit
 fun rejectChange(id: String) = Unit
 fun stop() { runCatching { ss.close() }; exec.shutdownNow() }
 companion object {
  fun startOnAvailablePort(
   currentRepositoriesProvider: () -> List<RepositoryInfo>,
   onChangeProposed: (PendingRepoChange) -> Unit
  ): RepositoryConfigServer? = listOf(8989, 8990, 0).firstNotNullOfOrNull { p ->
   runCatching { RepositoryConfigServer(ServerSocket(p), onChangeProposed) }.getOrNull()
  }
 }
}
