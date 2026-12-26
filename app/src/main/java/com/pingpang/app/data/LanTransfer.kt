package com.pingpang.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * 极简同 Wi-Fi / 热点局域网直传引擎（零外部服务端框架、零云端、零账号）：
 * - 发送端启动仅在当前页存活的临时只读 HTTP Server（随机端口 + 4 位一次性配对码）
 * - 接收端扫码或输入 IP:端口 + 配对码，通过 OkHttp 流式拉取并智能合并/覆盖
 * - 绝不传输 API Key
 */
object LanTransfer {

    data class EndpointInfo(
        val host: String,
        val port: Int,
        val pin: String,
    ) {
        val addressText: String get() = "$host:$port"
        fun toQrPayload(): String = "pp://$host:$port?pin=$pin&v=2"
    }

    data class RemoteMeta(
        val deviceName: String,
        val schemaVersion: Int,
        val sessionCount: Int,
        val matchCount: Int,
        val videoCount: Int,
        val photoCount: Int,
        val totalBytes: Long,
        val includeVideos: Boolean,
    )

    /** 解析二维码或手动输入 */
    fun parseQrPayload(raw: String): EndpointInfo? {
        val text = raw.trim()
        if (!text.startsWith("pp://")) return null
        return try {
            val uri = Uri.parse(text)
            val host = uri.host ?: return null
            val port = uri.port.takeIf { it > 0 } ?: return null
            val pin = uri.getQueryParameter("pin")?.takeIf { it.length == 4 } ?: return null
            EndpointInfo(host, port, pin)
        } catch (_: Exception) {
            null
        }
    }

    /** 探测当前手机在局域网或热点中的 IPv4 地址 */
    fun findLocalIpv4(): String? = try {
        val candidates = mutableListOf<Pair<Int, String>>()
        val ifaces = NetworkInterface.getNetworkInterfaces()
        while (ifaces.hasMoreElements()) {
            val iface = ifaces.nextElement()
            if (!iface.isUp || iface.isLoopback) continue
            val name = iface.name.lowercase()
            val priority = when {
                name.startsWith("wlan") -> 1
                name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap") -> 2
                name.startsWith("eth") -> 3
                else -> 4
            }
            val addrs = iface.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    val ip = addr.hostAddress ?: continue
                    if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                        candidates += priority to ip
                    }
                }
            }
        }
        candidates.minByOrNull { it.first }?.second
    } catch (_: Exception) {
        null
    }

    /** 生成清晰二维码 Bitmap */
    fun generateQrBitmap(content: String, sizePx: Int = 560): Bitmap? = try {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix[x, y]) Color.parseColor("#111827") else Color.WHITE)
            }
        }
        bmp
    } catch (_: Exception) {
        null
    }

    /** 从 CameraX ImageAnalysis Y 平面解码二维码 */
    fun decodeQrFromYuv(yBytes: ByteArray, width: Int, height: Int): String? = try {
        val source = PlanarYUVLuminanceSource(
            yBytes, width, height, 0, 0, width, height, false
        )
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        MultiFormatReader().decode(bitmap).text
    } catch (_: Exception) {
        null
    }

    /** 发送端临时只读局域网服务 */
    class Server(
        private val context: Context,
        private val versionName: String,
        private val versionCode: Int,
        private var includeVideos: Boolean,
        private val onLog: (String) -> Unit,
    ) {
        private var serverSocket: ServerSocket? = null
        private var acceptJob: Job? = null
        val pin: String = Random.nextInt(1000, 10000).toString()

        fun updateIncludeVideos(include: Boolean) {
            includeVideos = include
        }

        fun start(scope: CoroutineScope): EndpointInfo? {
            val ip = findLocalIpv4() ?: return null
            val socket = ServerSocket(0)
            serverSocket = socket
            val info = EndpointInfo(ip, socket.localPort, pin)
            acceptJob = scope.launch(Dispatchers.IO) {
                while (isActive && !socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch(Dispatchers.IO) { handleClient(client) }
                }
            }
            return info
        }

        fun stop() {
            acceptJob?.cancel()
            runCatching { serverSocket?.close() }
            serverSocket = null
        }

        private suspend fun handleClient(socket: Socket) {
            socket.use { s ->
                s.soTimeout = 30_000
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val requestLine = reader.readLine() ?: return
                // 读完 HTTP headers
                while (true) {
                    val line = reader.readLine()
                    if (line.isNullOrEmpty()) break
                }
                val parts = requestLine.split(" ")
                if (parts.size < 2 || parts[0] != "GET") {
                    writeTextResponse(s, 405, "Method Not Allowed")
                    return
                }
                val uri = Uri.parse("http://local${parts[1]}")
                if (uri.getQueryParameter("pin") != pin) {
                    writeTextResponse(s, 403, "Invalid PIN")
                    return
                }
                when (uri.path) {
                    "/meta" -> {
                        val summary = BackupManager.computeLocalSummary(context, includeVideos)
                        val json = JSONObject().apply {
                            put("deviceName", summary.deviceName)
                            put("schemaVersion", summary.schemaVersion)
                            put("sessionCount", summary.sessionCount)
                            put("matchCount", summary.matchCount)
                            put("videoCount", summary.videoCount)
                            put("photoCount", summary.photoCount)
                            put("totalBytes", summary.totalBytes)
                            put("includeVideos", includeVideos)
                        }
                        onLog("新手机已握手连接，等待确认接收")
                        writeJsonResponse(s, json.toString())
                    }
                    "/bundle" -> {
                        onLog("正在向新手机流式发送数据…")
                        val out = s.getOutputStream()
                        val header = "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: application/zip\r\n" +
                            "Connection: close\r\n\r\n"
                        out.write(header.toByteArray(Charsets.US_ASCII))
                        out.flush()
                        BackupManager.writeZipToStream(
                            context = context,
                            outputStream = out,
                            includeVideos = includeVideos,
                            versionName = versionName,
                            versionCode = versionCode,
                        )
                        out.flush()
                        onLog("数据发送完成！")
                    }
                    else -> writeTextResponse(s, 404, "Not Found")
                }
            }
        }

        private fun writeJsonResponse(socket: Socket, json: String) {
            val bytes = json.toByteArray(Charsets.UTF_8)
            val header = "HTTP/1.1 200 OK\r\n" +
                "Content-Type: application/json; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Connection: close\r\n\r\n"
            socket.getOutputStream().apply {
                write(header.toByteArray(Charsets.US_ASCII))
                write(bytes)
                flush()
            }
        }

        private fun writeTextResponse(socket: Socket, code: Int, text: String) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            val header = "HTTP/1.1 $code $text\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Connection: close\r\n\r\n"
            socket.getOutputStream().apply {
                write(header.toByteArray(Charsets.US_ASCII))
                write(bytes)
                flush()
            }
        }
    }

    /** 接收端客户端 */
    object Client {
        private val http = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .build()

        suspend fun fetchMeta(endpoint: EndpointInfo): RemoteMeta = withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("http://${endpoint.host}:${endpoint.port}/meta?pin=${endpoint.pin}")
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("连接失败（HTTP ${resp.code}），请核对配对码和同一 Wi-Fi")
                val obj = JSONObject(resp.body?.string() ?: error("空响应"))
                RemoteMeta(
                    deviceName = obj.optString("deviceName", "另一台手机"),
                    schemaVersion = obj.optInt("schemaVersion", 4),
                    sessionCount = obj.optInt("sessionCount", 0),
                    matchCount = obj.optInt("matchCount", 0),
                    videoCount = obj.optInt("videoCount", 0),
                    photoCount = obj.optInt("photoCount", 0),
                    totalBytes = obj.optLong("totalBytes", 0L),
                    includeVideos = obj.optBoolean("includeVideos", true),
                )
            }
        }

        suspend fun downloadBundle(
            context: Context,
            endpoint: EndpointInfo,
            expectedBytes: Long,
            onProgress: (downloadedBytes: Long, speedBytesPerSec: Long) -> Unit,
        ): File = withContext(Dispatchers.IO) {
            val target = File(context.cacheDir, "lan_recv_${System.currentTimeMillis()}.zip")
            val req = Request.Builder()
                .url("http://${endpoint.host}:${endpoint.port}/bundle?pin=${endpoint.pin}")
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("接收失败（HTTP ${resp.code}）")
                val body = resp.body ?: error("空数据流")
                val startTime = System.currentTimeMillis()
                var readTotal = 0L
                var lastReport = 0L
                val buf = ByteArray(64 * 1024)
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        while (true) {
                            val n = input.read(buf)
                            if (n == -1) break
                            output.write(buf, 0, n)
                            readTotal += n
                            val now = System.currentTimeMillis()
                            if (now - lastReport >= 200L) {
                                val elapsedSec = ((now - startTime).coerceAtLeast(1L)) / 1000.0
                                onProgress(readTotal, (readTotal / elapsedSec).toLong())
                                lastReport = now
                            }
                        }
                        output.flush()
                    }
                }
                val elapsedSec = ((System.currentTimeMillis() - startTime).coerceAtLeast(1L)) / 1000.0
                onProgress(readTotal, (readTotal / elapsedSec).toLong())
            }
            target
        }
    }
}
