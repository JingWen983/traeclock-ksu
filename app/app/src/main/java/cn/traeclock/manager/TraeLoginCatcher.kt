// Trae 授权回调的本机监听（端口 17388）。
//
// 背景：www.trae.cn/authorization 是 React SPA（脚本走 lf-cdn.trae.com.cn），且挂了字节的
// 风控 SDK（sdk-glue.js）。应用内 WebView 打开它常常渲染成白屏（页面在 WebView 环境下不出内容），
// 而系统浏览器一切正常——登录完成后浏览器会重定向到 REDIRECT_URI：
//     http://127.0.0.1:17388/authorize?code=…&loginTraceID=…
// 于是「浏览器授权」这条路必须由应用自己在 127.0.0.1:17388 上接住这次跳转，再把整条 URL
// 交给 traeclockctl trae-callback（它接受原始 URL，自己解析 code/refreshToken）。
package cn.traeclock.manager

import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException

class TraeLoginCatcher(
    private val onCallback: (String) -> Unit,
    private val onError: (String) -> Unit,
) {

    @Volatile private var server: ServerSocket? = null
    @Volatile private var stopped = false

    /** 开始监听。端口被占用（例如守护进程的 trae-wait 正在跑）会通过 [onError] 报出来。 */
    fun start() {
        stop()
        stopped = false
        Thread({ runLoop() }, "trae-login-catcher").apply { isDaemon = true }.start()
    }

    fun stop() {
        stopped = true
        val s = server
        server = null
        runCatching { s?.close() }
    }

    private fun runLoop() {
        try {
            val socket = ServerSocket()
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(InetAddress.getByName(LOOPBACK), PORT))
            socket.soTimeout = 1000
            server = socket
            while (!stopped) {
                val client = try {
                    socket.accept()
                } catch (e: SocketTimeoutException) {
                    continue
                }
                client.use { conn ->
                    // ServerSocket.soTimeout only covers accept(); cap stalled clients too
                    // so a half-open connection cannot block the loop from real callbacks.
                    conn.soTimeout = 5000
                    val url = try {
                        readCallbackUrl(conn.getInputStream())
                    } catch (e: Exception) {
                        null
                    }
                    if (url == null) {
                        // favicon / 探测请求：给个空响应，继续等真正的回调
                        respond(conn.getOutputStream(), 404, "", "text/plain; charset=utf-8")
                    } else {
                        respond(conn.getOutputStream(), 200, DONE_PAGE, "text/html; charset=utf-8")
                        stop()
                        onCallback(url)
                        return
                    }
                }
            }
        } catch (e: Throwable) {
            if (!stopped) onError(e.message ?: e.javaClass.simpleName)
        }
    }

    /** 读请求行，只有 /authorize 才算回调；返回可直接喂给 trae-callback 的完整 URL。 */
    private fun readCallbackUrl(input: InputStream): String? {
        val head = StringBuilder()
        val buf = ByteArray(1)
        while (head.length < MAX_HEAD) {
            val n = input.read(buf)
            if (n <= 0) break
            head.append(buf[0].toInt().toChar())
            if (head.endsWith("\r\n\r\n")) break
        }
        val requestLine = head.lineSequence().firstOrNull() ?: return null
        val parts = requestLine.split(' ')
        if (parts.size < 2) return null
        val target = parts[1]
        if (!target.startsWith("/authorize")) return null
        return "http://127.0.0.1:" + PORT + target
    }

    private fun respond(out: OutputStream, code: Int, body: String, contentType: String) {
        val payload = body.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 " + code + " " + (if (code == 200) "OK" else "Not Found") + "\r\n" +
            "Content-Type: " + contentType + "\r\n" +
            "Content-Length: " + payload.size + "\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.write(payload)
        out.flush()
    }

    companion object {
        /** 与 trae_oauth::LOOPBACK_PORT / REDIRECT_URI 保持一致 */
        const val PORT = 17388
        private const val LOOPBACK = "127.0.0.1"
        private const val MAX_HEAD = 8192
        private const val DONE_PAGE =
            "<!doctype html><meta name=viewport content=\"width=device-width,initial-scale=1\">" +
            "<title>授权完成</title>" +
            "<body style=\"margin:0;padding:56px 24px;text-align:center;font-family:sans-serif;" +
            "background:#111;color:#eee\">" +
            "<h2 style=\"font-weight:600\">授权完成</h2>" +
            "<p style=\"opacity:.7\">可以关闭本页，返回 TraeClock 查看结果。</p></body>"
    }
}
