package org.breeze.launcher.remote

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.InputEvent
import android.hardware.input.InputManager
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.Executors

/**
 * Tiny dependency-free HTTP server that serves a phone-friendly remote control page
 * and injects D-pad / media keys into Android's input pipeline. Runs inside the
 * Breeze launcher (HOME) process; requires the platform-signed INJECT_EVENTS
 * permission in the system image (see device tree privapp setup).
 */
class BreezeWebRemoteServer(
    private val context: Context,
    private val launchApp: (String) -> Boolean,
) {
    @Volatile
    private var running = false
    @Volatile
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val workerPool = Executors.newCachedThreadPool()

    fun start(port: Int = DEFAULT_PORT): String? {
        if (running) return null
        return try {
            val socket = ServerSocket()
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(port))
            serverSocket = socket
            running = true
            acceptThread = Thread({
                while (running) {
                    try {
                        val client = socket.accept()
                        workerPool.execute { handleClient(client) }
                    } catch (_: Exception) {
                        if (running) {
                            runCatching { Thread.sleep(80) }
                        }
                    }
                }
            }, "BreezeWebRemote").apply {
                isDaemon = true
                start()
            }
            null
        } catch (error: Exception) {
            running = false
            runCatching { serverSocket?.close() }
            serverSocket = null
            "Could not start web remote on port $port: ${error.message ?: "error"}"
        }
    }

    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
        workerPool.shutdownNow()
    }

    private fun handleClient(client: java.net.Socket) {
        client.use { socket ->
            runCatching { socket.soTimeout = 4000 }
            val input = socket.getInputStream().bufferedReader(Charsets.UTF_8)
            val requestLine = input.readLine() ?: return
            // Drain headers (we only need Content-Length if a POST body exists).
            var contentLength = 0
            while (true) {
                val line = input.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                }
            }
            if (contentLength > 0) {
                val discard = CharArray(minOf(contentLength, 4096))
                input.read(discard)
            }
            val parts = requestLine.split(' ')
            val method = parts.getOrNull(0) ?: "GET"
            val target = parts.getOrNull(1) ?: "/"
            val uri = Uri.parse("http://breeze.local$target")
            val path = uri.path ?: "/"
            val params = uri.queryParameterNames.associateWith { uri.getQueryParameter(it).orEmpty() }
            val (status, contentType, body) = route(method, path, params)
            val bytes = body.toByteArray(Charsets.UTF_8)
            val header = buildString {
                append("HTTP/1.1 $status \r\n")
                append("Content-Type: $contentType; charset=utf-8\r\n")
                append("Content-Length: ${bytes.size}\r\n")
                append("Cache-Control: no-store\r\n")
                append("Connection: close\r\n")
                append("\r\n")
            }
            val out = socket.getOutputStream()
            out.write(header.toByteArray(Charsets.UTF_8))
            out.write(bytes)
            out.flush()
        }
    }

    private fun route(method: String, path: String, params: Map<String, String>): Triple<Int, String, String> {
        if (method != "GET" && method != "POST") {
            return Triple(405, "text/plain", "Method not allowed")
        }
        return when (path) {
            "/", "/index.html" -> Triple(200, "text/html", REMOTE_HTML)
            "/favicon.ico" -> Triple(204, "text/plain", "")
            "/status" -> Triple(
                200,
                "application/json",
                """{"ok":true,"device":"${escapeJson(android.os.Build.MODEL ?: "Breeze OS")}"}""",
            )
            "/key" -> {
                val code = params["code"]?.toIntOrNull()
                if (code == null || code !in 0..300) {
                    Triple(400, "application/json", """{"ok":false,"error":"bad key code"}""")
                } else {
                    val ok = injectKey(code)
                    if (ok) {
                        Triple(200, "application/json", """{"ok":true,"code":$code}""")
                    } else {
                        Triple(
                            200,
                            "application/json",
                            """{"ok":false,"code":$code,"error":"key injection not available"}""",
                        )
                    }
                }
            }
            "/app" -> {
                val name = params["name"].orEmpty().lowercase()
                if (name != "wholphin" && name != "jellyfin") {
                    Triple(400, "application/json", """{"ok":false,"error":"unknown app"}""")
                } else {
                    val ok = launchApp(name)
                    Triple(
                        200,
                        "application/json",
                        """{"ok":$ok,"app":"$name","error":"${if (ok) "" else "app not installed"}"}""",
                    )
                }
            }
            else -> Triple(404, "text/plain", "Not found")
        }
    }

    private fun injectKey(keyCode: Int): Boolean {
        val inputManager = context.getSystemService(InputManager::class.java) ?: return false
        return try {
            val method = InputManager::class.java.getMethod(
                "injectInputEvent",
                InputEvent::class.java,
                Integer.TYPE,
            )
            val now = SystemClock.uptimeMillis()
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0).apply {
                source = InputDevice.SOURCE_KEYBOARD
            }
            val up = KeyEvent(now, now + 40, KeyEvent.ACTION_UP, keyCode, 0).apply {
                source = InputDevice.SOURCE_KEYBOARD
            }
            val downOk = method.invoke(inputManager, down, INJECT_MODE_ASYNC) as? Boolean ?: false
            val upOk = method.invoke(inputManager, up, INJECT_MODE_ASYNC) as? Boolean ?: false
            downOk || upOk
        } catch (_: Exception) {
            false
        }
    }

    private fun escapeJson(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")

    companion object {
        const val DEFAULT_PORT = 8088
        private const val INJECT_MODE_ASYNC = 0
    }

    private val REMOTE_HTML = """
<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<title>Breeze Remote</title>
<style>
  :root { color-scheme: dark; }
  * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
  body { margin: 0; min-height: 100vh; background: radial-gradient(circle at 50% 0%, #243247 0%, #0b1018 62%, #05070b 100%);
         color: #f5f7fb; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
         display: flex; flex-direction: column; align-items: center; padding: 22px 16px 34px; gap: 18px; }
  h1 { margin: 0; font-size: 18px; letter-spacing: 3px; font-weight: 700; color: #8cc8ff; text-transform: uppercase; }
  .status { color: #95a3b8; font-size: 13px; min-height: 18px; }
  .remote { width: min(360px, 100%); background: linear-gradient(160deg, #1a2433, #111823); border: 1px solid #2b3b51;
            border-radius: 38px; padding: 22px; box-shadow: 0 22px 60px rgba(0,0,0,.55), inset 0 1px 0 rgba(255,255,255,.06); }
  .pad { display: grid; grid-template-columns: repeat(3, 1fr); gap: 10px; margin-bottom: 16px; }
  button { border: 0; border-radius: 20px; color: #f5f7fb; background: #243247; font-size: 17px; font-weight: 600;
           padding: 16px 10px; cursor: pointer; transition: transform .06s ease, background .15s ease;
           box-shadow: inset 0 1px 0 rgba(255,255,255,.08), 0 4px 12px rgba(0,0,0,.35); touch-action: manipulation; }
  button:active { transform: scale(.96); background: #345174; }
  .pad .up { grid-column: 2; grid-row: 1; }
  .pad .left { grid-column: 1; grid-row: 2; }
  .pad .ok { grid-column: 2; grid-row: 2; background: linear-gradient(160deg, #5ea8ff, #2c6fd6); font-size: 16px; }
  .pad .right { grid-column: 3; grid-row: 2; }
  .pad .down { grid-column: 2; grid-row: 3; }
  .row { display: grid; grid-template-columns: repeat(3, 1fr); gap: 10px; margin-top: 10px; }
  .row.two { grid-template-columns: repeat(2, 1fr); }
  .small { font-size: 14px; padding: 13px 8px; border-radius: 16px; }
  .apps { display: grid; grid-template-columns: repeat(2, 1fr); gap: 10px; width: min(360px, 100%); }
  .apps button { background: #16271f; }
  .volume { display: grid; grid-template-columns: repeat(3, 1fr); gap: 10px; }
  .hint { color: #6e7f95; font-size: 12px; text-align: center; line-height: 1.45; max-width: 340px; }
</style>
</head>
<body>
  <h1>Breeze Remote</h1>
  <div class="status" id="status">Ready</div>
  <div class="remote">
    <div class="pad">
      <button class="up" data-key="19" aria-label="Up">&#9650;</button>
      <button class="left" data-key="21" aria-label="Left">&#9664;</button>
      <button class="ok" data-key="23" aria-label="OK">OK</button>
      <button class="right" data-key="22" aria-label="Right">&#9654;</button>
      <button class="down" data-key="20" aria-label="Down">&#9660;</button>
    </div>
    <div class="row">
      <button class="small" data-key="4">Back</button>
      <button class="small" data-key="3">Home</button>
      <button class="small" data-key="82">Menu</button>
    </div>
    <div class="row">
      <button class="small" data-key="85">Play / Pause</button>
      <button class="small" data-key="88">Previous</button>
      <button class="small" data-key="87">Next</button>
    </div>
    <div class="row volume" style="margin-top:16px">
      <button class="small" data-key="25">Vol &#8722;</button>
      <button class="small" data-key="164">Mute</button>
      <button class="small" data-key="24">Vol +</button>
    </div>
  </div>
  <div class="apps">
    <button data-app="wholphin">Open Wholphin</button>
    <button data-app="jellyfin">Open Jellyfin</button>
  </div>
  <div class="hint">Connect your phone to the same Wi-Fi network as Breeze OS. Arrow keys and Enter also work from a hardware keyboard.</div>
<script>
  var statusEl = document.getElementById('status');
  var pending = 0;
  function setStatus(text) { statusEl.textContent = text; }
  function request(url) {
    pending++;
    setStatus('Sending...');
    fetch(url, { cache: 'no-store' }).then(function (r) { return r.json(); }).then(function (data) {
      pending--;
      if (data && data.ok) {
        setStatus(pending > 0 ? 'Sending...' : 'Sent');
      } else {
        setStatus((data && data.error) ? data.error : 'Not available');
      }
    }).catch(function () { pending--; setStatus('Connection failed'); });
  }
  function press(code) { request('/key?code=' + encodeURIComponent(code)); }
  document.querySelectorAll('[data-key]').forEach(function (el) {
    el.addEventListener('click', function () { press(el.getAttribute('data-key')); });
  });
  document.querySelectorAll('[data-app]').forEach(function (el) {
    el.addEventListener('click', function () { request('/app?name=' + encodeURIComponent(el.getAttribute('data-app'))); });
  });
  document.addEventListener('keydown', function (event) {
    var map = { ArrowUp: '19', ArrowDown: '20', ArrowLeft: '21', ArrowRight: '22', Enter: '23', Backspace: '4', Escape: '4', ' ': '85' };
    var code = map[event.key];
    if (code) { event.preventDefault(); press(code); }
  });
</script>
</body>
</html>
"""
}
