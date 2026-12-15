package app.axon.launcher

import android.util.Log
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Network debugging (developer menu): a small HTTP server in the local network, to control and inspect the
 * launcher from a computer without ADB. Off by default. Every request needs the PIN shown in the developer menu;
 * after [MAX_WRONG] wrong PINs in a row it refuses everything for [LOCK_MS]. See docs/DEVELOPERS.md.
 */
class DebugServer(private val host: Host, val port: Int = PORT) {
    /** What the server asks of the launcher; each call runs on the main thread. */
    interface Host {
        fun status(): String
        fun key(code: Int, hold: Boolean): Boolean
        fun dev(entry: String): Boolean
        fun open(screen: String): Boolean
        fun screenshot(): ByteArray?
        fun frames(): String
        fun log(lines: Int): String
        fun crashes(): String
    }

    /** New on every start. */
    val pin: String = (SecureRandom().nextInt(900_000) + 100_000).toString()

    private val running = AtomicBoolean(false)
    private var socket: ServerSocket? = null
    private val pool = Executors.newFixedThreadPool(3) { r -> Thread(r, "axon-debug").apply { isDaemon = true } }
    private var wrong = 0
    private var lockedUntil = 0L

    fun start() {
        if (!running.compareAndSet(false, true)) return
        Thread({
            try {
                val s = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(port)) }
                socket = s
                Log.i(Axon.TAG, "Network debugging on port $port")
                while (running.get()) {
                    val client = try { s.accept() } catch (_: Exception) { break }
                    pool.execute { handle(client) }
                }
            } catch (e: Exception) {
                Log.w(Axon.TAG, "Network debugging: can't open port $port", e)
            } finally {
                running.set(false)
            }
        }, "axon-debug-accept").apply { isDaemon = true }.start()
    }

    fun stop() {
        running.set(false)
        try { socket?.close() } catch (_: Exception) {}
        socket = null
        pool.shutdownNow()
        Log.i(Axon.TAG, "Network debugging off")
    }

    private class Request(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>)

    private fun handle(client: Socket) {
        client.use { c ->
            c.soTimeout = 10_000
            val out = c.getOutputStream()
            val req = try { read(BufferedInputStream(c.getInputStream())) } catch (_: SocketTimeoutException) { null } catch (_: Exception) { null }
                ?: return
            try {
                route(req, out)
            } catch (e: Exception) {
                Log.w(Axon.TAG, "Network debugging: ${req.path} failed", e)
                send(out, 500, "text/plain", "error: ${e.message}".toByteArray())
            }
        }
    }

    private fun route(req: Request, out: OutputStream) {
        // The control page itself carries no data; it asks for the PIN and sends it with every call.
        if (req.path == "/" || req.path == "/index.html") {
            send(out, 200, "text/html; charset=utf-8", PAGE.toByteArray())
            return
        }
        if (!req.path.startsWith("/api/")) { send(out, 404, "text/plain", "not found".toByteArray()); return }
        val now = System.currentTimeMillis()
        val authorized = synchronized(this) {
            if (now < lockedUntil) return send(out, 429, "text/plain", "too many wrong PINs, wait".toByteArray())
            val given = req.query["pin"] ?: req.headers["x-axon-pin"]
            if (given == pin) { wrong = 0; true } else {
                wrong++
                if (wrong >= MAX_WRONG) { lockedUntil = now + LOCK_MS; wrong = 0 }
                false
            }
        }
        if (!authorized) return send(out, 401, "text/plain", "PIN required (developer menu → Network debugging)".toByteArray())
        val name = req.path.removePrefix("/api/")
        when (name) {
            "status" -> send(out, 200, "application/json", host.status().toByteArray())
            "key" -> {
                val raw = req.query["code"].orEmpty()
                val code = android.view.KeyEvent.keyCodeFromString(if (raw.startsWith("KEYCODE_")) raw else "KEYCODE_$raw")
                if (code == android.view.KeyEvent.KEYCODE_UNKNOWN) return send(out, 400, "text/plain", "unknown key $raw".toByteArray())
                ok(out, host.key(code, req.query["hold"] == "1" || req.query["hold"] == "true"))
            }
            "dev" -> ok(out, host.dev(req.query["entry"].orEmpty()))
            "open" -> ok(out, host.open(req.query["screen"].orEmpty()))
            "screenshot" -> host.screenshot()?.let { send(out, 200, "image/png", it) } ?: send(out, 503, "text/plain", "no screenshot".toByteArray())
            "crashes" -> send(out, 200, "text/plain; charset=utf-8", host.crashes().toByteArray())
            "frames" -> send(out, 200, "application/json", host.frames().toByteArray())
            "log" -> send(out, 200, "text/plain; charset=utf-8", host.log((req.query["lines"]?.toIntOrNull() ?: 200).coerceIn(1, 2000)).toByteArray())
            else -> send(out, 404, "text/plain", "unknown: $name".toByteArray())
        }
    }

    private fun ok(out: OutputStream, done: Boolean) =
        send(out, if (done) 200 else 400, "application/json", (if (done) "{\"ok\":true}" else "{\"ok\":false}").toByteArray())

    private fun read(input: InputStream): Request? {
        val head = StringBuilder()
        // Headers only; requests carry no body.
        while (head.length < 16_384) {
            val b = input.read()
            if (b < 0) return null
            head.append(b.toChar())
            if (head.endsWith("\r\n\r\n") || head.endsWith("\n\n")) break
        }
        val lines = head.lines().filter { it.isNotBlank() }
        val parts = lines.firstOrNull()?.split(' ') ?: return null
        if (parts.size < 2) return null
        val target = parts[1]
        val path = target.substringBefore('?')
        val query = target.substringAfter('?', "").split('&').filter { it.contains('=') }.associate {
            URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
        }
        val headers = lines.drop(1).filter { it.contains(':') }.associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
        return Request(parts[0], path, query, headers)
    }

    private fun send(out: OutputStream, code: Int, type: String, body: ByteArray) {
        val reason = when (code) { 200 -> "OK"; 400 -> "Bad Request"; 401 -> "Unauthorized"; 404 -> "Not Found"; 429 -> "Too Many Requests"; 503 -> "Unavailable"; else -> "Error" }
        out.write("HTTP/1.1 $code $reason\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(body)
        out.flush()
    }

    companion object {
        const val PORT = 8765
        const val MAX_WRONG = 6
        const val LOCK_MS = 30_000L

        /** The control page: remote, developer entries, status, screenshot and log. */
        private val PAGE = """
<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Axon Launcher – network debugging</title>
<style>
body{font-family:system-ui,sans-serif;background:#111418;color:#e2e2e6;margin:0;padding:24px;max-width:1100px}
h1{font-size:20px;margin:0 0 16px}h2{font-size:15px;margin:24px 0 8px;color:#a6c8ff}
button{background:#2a2f36;color:#e2e2e6;border:0;border-radius:10px;padding:10px 14px;margin:3px;font-size:14px;cursor:pointer}
button:hover{background:#3a414b}.pad{display:grid;grid-template-columns:repeat(3,64px);gap:6px}.pad button{margin:0;height:52px}
pre{background:#0b0d10;padding:12px;border-radius:10px;overflow:auto;max-height:320px;font-size:12px}
img{max-width:100%;border-radius:10px;background:#000}input{font-size:18px;padding:8px;border-radius:8px;border:0;width:120px}
.row{display:flex;gap:32px;flex-wrap:wrap}
</style></head><body>
<h1>Axon Launcher – network debugging</h1>
<div id="login"><p>PIN from the developer menu (Network debugging):</p><input id="pin" inputmode="numeric" maxlength="6"> <button onclick="savePin()">Connect</button><p id="err"></p></div>
<div id="app" hidden>
<div class="row"><div><h2>Remote</h2>
<div class="pad"><span></span><button onclick="key('DPAD_UP')">▲</button><span></span>
<button onclick="key('DPAD_LEFT')">◀</button><button onclick="key('DPAD_CENTER')">OK</button><button onclick="key('DPAD_RIGHT')">▶</button>
<span></span><button onclick="key('DPAD_DOWN')">▼</button><span></span></div>
<p><button onclick="key('DPAD_CENTER',1)">Hold OK</button><button onclick="key('BACK')">Back</button><button onclick="key('MEDIA_PLAY_PAUSE')">Play/pause</button></p>
<p>Keyboard: arrow keys, Enter, Esc.</p></div>
<div><h2>Open</h2><p>
<button onclick="api('open?screen=home')">Home</button><button onclick="api('open?screen=allApps')">All apps</button><button onclick="api('open?screen=search')">Search</button>
<button onclick="api('open?screen=settings')">Settings</button><button onclick="api('open?screen=developer')">Developer menu</button></p>
<h2>Developer menu</h2><p id="dev"></p></div></div>
<h2>Screen <button onclick="shot()">Refresh</button> <label><input type="checkbox" id="live"> live</label></h2><img id="shot">
<div class="row"><div style="flex:1"><h2>Status <button onclick="status()">Refresh</button></h2><pre id="status"></pre></div>
<div style="flex:1"><h2>Frames <button onclick="frames()">Refresh</button></h2><pre id="frames"></pre></div></div>
<h2>Log <button onclick="log()">Refresh</button></h2><pre id="log"></pre>
<h2>Crashes <button onclick="crashes()">Refresh</button></h2><pre id="crashes"></pre>
</div>
<script>
const DEV=["demo","testProfiles","testMedia","testApps","testInputs","testTitles","lowBattery","network","clock","grid","fps","keys","rtl","fontScale","barOutline","progressBar","trace","touch","playerPressGap","simulateUpdate","simulateUpdateFailure","offlineSearch","trimMemory","checkUpdate","rebind","mediaAccess","clearHistory","dumpState","clearCrashes","resetDev"];
let pin=localStorage.getItem('axonPin')||'';
async function api(p,o={}){const r=await fetch('/api/'+p+(p.includes('?')?'&':'?')+'pin='+pin,{method:o.method||'POST'});if(r.status==401||r.status==429){logout(r.status==429?'Too many wrong PINs, wait 30 s.':'Wrong PIN.');throw 0}return r}
function logout(m){localStorage.removeItem('axonPin');document.getElementById('app').hidden=true;document.getElementById('login').hidden=false;document.getElementById('err').textContent=m||''}
async function savePin(){pin=document.getElementById('pin').value.trim();try{await api('status',{method:'GET'});localStorage.setItem('axonPin',pin);start()}catch(e){}}
async function key(c,h){await api('key?code='+c+(h?'&hold=1':''));setTimeout(shot,350)}
async function status(){document.getElementById('status').textContent=JSON.stringify(await (await api('status',{method:'GET'})).json(),null,2)}
async function frames(){document.getElementById('frames').textContent=JSON.stringify(await (await api('frames',{method:'GET'})).json(),null,2)}
async function log(){document.getElementById('log').textContent=await (await api('log?lines=200',{method:'GET'})).text()}
async function crashes(){document.getElementById('crashes').textContent=await (await api('crashes',{method:'GET'})).text()}
async function shot(){const b=await (await api('screenshot',{method:'GET'})).blob();document.getElementById('shot').src=URL.createObjectURL(b)}
function start(){document.getElementById('login').hidden=true;document.getElementById('app').hidden=false;
document.getElementById('dev').innerHTML=DEV.map(d=>'<button onclick="api(\'dev?entry='+d+'\')">'+d+'</button>').join('');status();frames();log();crashes();shot()}
document.addEventListener('keydown',e=>{if(document.getElementById('app').hidden)return;const m={ArrowUp:'DPAD_UP',ArrowDown:'DPAD_DOWN',ArrowLeft:'DPAD_LEFT',ArrowRight:'DPAD_RIGHT',Enter:'DPAD_CENTER',Escape:'BACK'}[e.key];if(m){e.preventDefault();key(m)}});
setInterval(()=>{if(document.getElementById('live').checked)shot()},1000);
if(pin)api('status',{method:'GET'}).then(start).catch(()=>{});
</script></body></html>
""".trimIndent()
    }
}
