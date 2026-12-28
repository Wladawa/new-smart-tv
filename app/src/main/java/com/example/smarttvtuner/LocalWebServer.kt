package com.example.smarttvtuner

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale

class LocalWebServer(
    private val context: Context,
    private val adbManager: AdbManager,
    private val aiManager: AiAssistantManager,
    private val getIptvPlaylistUrl: () -> String = { "" },
    private val onSaveIptvPlaylist: (String) -> Unit = {},
    private val onExportProfileBackup: () -> String = { "{}" },
    private val onImportProfileBackup: (String) -> Pair<Boolean, String> = { false to "Не поддерживается" },
    private val onRemoteAiPrompt: (String) -> Unit
) {
    private var serverSocket: ServerSocket? = null
    private val serverScope = CoroutineScope(Dispatchers.IO + Job())
    private var isRunning = false
    val port = 8080

    fun getLocalIpAddress(): String {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val intf = interfaces.nextElement()
                val addrs = intf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        return addr.hostAddress ?: "127.0.0.1"
                    }
                }
            }
        } catch (_: Exception) {
        }
        return "127.0.0.1"
    }

    fun getServerUrl(): String = "http://${getLocalIpAddress()}:$port"

    fun start() {
        if (isRunning) return
        isRunning = true
        serverScope.launch {
            try {
                serverSocket = ServerSocket().apply {
                    reuseAddress = true
                    bind(java.net.InetSocketAddress(port))
                }
                while (isRunning) {
                    val client = serverSocket?.accept() ?: break
                    launch { handleClient(client) }
                }
            } catch (_: Exception) {
            }
        }
    }

    fun stop() {
        isRunning = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
    }

    private suspend fun dispatchRemoteKey(rawKey: String) {
        val key = sanitizeRemoteKeyCode(rawKey) ?: return
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
        when (key) {
            "KEYCODE_HOME", "3" -> {
                VoiceButtonService.performHomeAction(context)
                return
            }
            "KEYCODE_BACK", "4" -> {
                if (VoiceButtonService.performBackAction()) return
            }
            "KEYCODE_VOLUME_UP", "24" -> {
                audioManager?.adjustStreamVolume(
                    android.media.AudioManager.STREAM_MUSIC,
                    android.media.AudioManager.ADJUST_RAISE,
                    android.media.AudioManager.FLAG_SHOW_UI
                )
                return
            }
            "KEYCODE_VOLUME_DOWN", "25" -> {
                audioManager?.adjustStreamVolume(
                    android.media.AudioManager.STREAM_MUSIC,
                    android.media.AudioManager.ADJUST_LOWER,
                    android.media.AudioManager.FLAG_SHOW_UI
                )
                return
            }
            "KEYCODE_VOLUME_MUTE", "164" -> {
                if (audioManager != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                    audioManager.adjustStreamVolume(
                        android.media.AudioManager.STREAM_MUSIC,
                        android.media.AudioManager.ADJUST_TOGGLE_MUTE,
                        android.media.AudioManager.FLAG_SHOW_UI
                    )
                    return
                }
            }
            "KEYCODE_MEDIA_PLAY_PAUSE", "85" -> {
                if (audioManager != null) {
                    audioManager.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                    audioManager.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                    return
                }
            }
        }
        adbManager.executeShell("input keyevent $key")
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 5000
            val input = s.getInputStream()
            val headerBuf = java.io.ByteArrayOutputStream()
            var prev3 = 0
            var prev2 = 0
            var prev1 = 0
            while (true) {
                val b = input.read()
                if (b == -1) break
                headerBuf.write(b)
                if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                    break
                }
                prev3 = prev2
                prev2 = prev1
                prev1 = b
                if (headerBuf.size() > 16384) break
            }
            val headerText = headerBuf.toString("UTF-8")
            val headerLines = headerText.split("\r\n")
            val requestLine = headerLines.firstOrNull()?.trim() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return

            val method = parts[0]
            val path = parts[1]

            var contentLength = 0
            for (i in 1 until headerLines.size) {
                val h = headerLines[i]
                if (h.lowercase().startsWith("content-length:")) {
                    contentLength = h.substringAfter(":").trim().toIntOrNull() ?: 0
                }
            }

            var body = ""
            if (contentLength in 1..524288) {
                val bodyBytes = ByteArray(contentLength)
                var totalRead = 0
                while (totalRead < contentLength) {
                    val read = input.read(bodyBytes, totalRead, contentLength - totalRead)
                    if (read == -1) break
                    totalRead += read
                }
                body = String(bodyBytes, 0, totalRead, Charsets.UTF_8)
            }

            val responseBody: String
            var contentType = "application/json; charset=utf-8"
            var extraHeaders = ""

            when {
                method == "GET" && path == "/" -> {
                    contentType = "text/html; charset=utf-8"
                    responseBody = buildMobileWebUi()
                }
                method == "GET" && path == "/diag" -> {
                    contentType = "text/plain; charset=utf-8"
                    responseBody = DiagnosticsReporter.buildLocalDiagText(context)
                }
                method == "GET" && path == "/api/diagnostics" -> {
                    contentType = "application/json; charset=utf-8"
                    extraHeaders = "Content-Disposition: attachment; filename=\"new_smart_diagnostics.json\"\r\n"
                    responseBody = DiagnosticsReporter.buildManualDiagnosticJson(
                        context,
                        note = "Выгрузка диагностики через веб-панель :8080"
                    )
                }
                method == "POST" && path == "/api/diagnostics_send" -> {
                    val json = runCatching { JSONObject(body) }.getOrNull()
                    val note = json?.optString("note", "")?.trim().orEmpty()
                    val reqType = json?.optString("type", "")?.trim()?.lowercase().orEmpty()
                    val (ok, msg) = when {
                        reqType == "feature" && note.isNotBlank() ->
                            DiagnosticsReporter.sendFeatureRequest(context, note, "web_panel")
                        note.isNotBlank() ->
                            DiagnosticsReporter.sendUserBugReport(context, note, "web_panel")
                        else ->
                            DiagnosticsReporter.sendManualDiagnosticSnapshot(context, "Отправка диагностики с телефона (:8080)")
                    }
                    val safeMsg = msg.replace("\\", "\\\\").replace("\"", "\\\"")
                    responseBody = """{"ok":$ok,"status":"$safeMsg"}"""
                }
                method == "POST" && path == "/api/diagnostics_config" -> {
                    val json = JSONObject(body)
                    val ep = json.optString("endpoint", "").trim()
                    val sec = json.optString("secret", "").trim()
                    val effectiveSec = sec.ifBlank { DiagnosticsReporter.getAppSecret(context) }
                    val autoOn = json.optBoolean("autoEnabled", true)
                    DiagnosticsReporter.saveCloudConfig(context, ep, effectiveSec)
                    DiagnosticsReporter.setAutoReportEnabled(context, autoOn)
                    responseBody = """{"ok":true,"status":"Настройки облачной диагностики сохранены"}"""
                }
                method == "GET" && path == "/api/backup_export" -> {
                    contentType = "application/json; charset=utf-8"
                    extraHeaders = "Content-Disposition: attachment; filename=\"new_smart_profile.json\"\r\n"
                    responseBody = onExportProfileBackup()
                }
                method == "POST" && path == "/api/backup_import" -> {
                    val (ok, msg) = onImportProfileBackup(body)
                    val safeMsg = msg.replace("\\", "\\\\").replace("\"", "\\\"")
                    responseBody = """{"ok":$ok,"status":"$safeMsg"}"""
                }
                method == "POST" && path == "/api/key" -> {
                    val json = JSONObject(body)
                    val safeKey = sanitizeRemoteKeyCode(json.optString("key"))
                    if (safeKey != null) {
                        dispatchRemoteKey(safeKey)
                        responseBody = """{"ok":true}"""
                    } else {
                        responseBody = """{"ok":false,"error":"invalid_key"}"""
                    }
                }
                method == "POST" && path == "/api/search" -> {
                    val json = JSONObject(body)
                    val query = json.optString("query")
                    val target = json.optString("target", "lampa")
                    if (query.isNotEmpty()) {
                        aiManager.openSearchOnTv(query, preferYouTube = (target == "youtube"))
                    }
                    responseBody = """{"ok":true}"""
                }
                method == "POST" && path == "/api/ai_prompt" -> {
                    val json = JSONObject(body)
                    val prompt = json.optString("prompt")
                    if (prompt.isNotEmpty()) {
                        onRemoteAiPrompt(prompt)
                    }
                    responseBody = """{"ok":true}"""
                }
                method == "POST" && path == "/api/sync_profile" -> {
                    val json = JSONObject(body)
                    val id = json.optString("id", "gemini")
                    val wakeWords = json.optString("wakeWords", "")
                    val apiKey = json.optString("apiKey", "")
                    val model = json.optString("model", "")
                    val endpoint = json.optString("endpoint", "")
                    aiManager.saveProfile(id, wakeWords, apiKey, model, endpoint)
                    responseBody = """{"ok":true,"status":"${aiManager.getSummaryStatus()}"}"""
                }
                method == "POST" && path == "/api/iptv_playlist" -> {
                    val json = JSONObject(body)
                    val url = json.optString("url", "").trim()
                    onSaveIptvPlaylist(url)
                    responseBody = """{"ok":true,"status":"Плейлист IPTV сохранён"}"""
                }
                else -> {
                    contentType = "text/plain; charset=utf-8"
                    responseBody = "OK"
                }
            }

            val bytes = responseBody.toByteArray(Charsets.UTF_8)
            val header = "HTTP/1.1 200 OK\r\n" +
                    "Content-Type: $contentType\r\n" +
                    extraHeaders +
                    "Content-Length: ${bytes.size}\r\n" +
                    "Connection: close\r\n\r\n"

            s.getOutputStream().apply {
                write(header.toByteArray(Charsets.UTF_8))
                write(bytes)
                flush()
            }
        }
    }

    private fun buildMobileWebUi(): String {
        val profiles = aiManager.getProfiles()
        val gemini = profiles.first { it.id == "gemini" }
        val openai = profiles.first { it.id == "openai" }
        val custom = profiles.first { it.id == "custom" }

        return """
<!DOCTYPE html>
<html lang="ru">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<title>New Smart — ИИ, IPTV и Пульт</title>
<style>
  body { background:#0d1117; color:#f0f6fc; font-family:-apple-system,sans-serif; margin:0; padding:16px; }
  h2 { margin:0 0 12px; font-size:20px; }
  .card { background:#161b22; border:1px solid #30363d; border-radius:14px; padding:14px; margin-bottom:14px; }
  .title { font-weight:700; font-size:16px; margin-bottom:6px; color:#58a6ff; }
  .hint { font-size:13px; color:#8b949e; margin-bottom:10px; line-height:1.4; }
  input { width:100%; box-sizing:border-box; padding:11px; border-radius:10px; border:1px solid #30363d; background:#0d1117; color:#fff; font-size:14px; margin-bottom:8px; }
  .row { display:flex; gap:8px; }
  button { flex:1; padding:12px; border:none; border-radius:10px; font-size:14px; font-weight:600; color:#fff; background:#238636; cursor:pointer; }
  button.sec { background:#1f6feb; }
  button.dark { background:#21262d; border:1px solid #30363d; }
  .dpad { display:grid; grid-template-columns:repeat(3,1fr); gap:8px; max-width:240px; margin:10px auto; }
  .dpad button { height:50px; font-size:18px; }
</style>
</head>
<body>
  <h2>🤖 New Smart — Управление ТВ</h2>

  <div class="card">
    <div class="title">1. Google Gemini (Позывной с пульта)</div>
    <div class="hint">Нажмите микрофон на пульте и скажите: <b>«Геша, ...»</b> или свой позывной.</div>
    <input id="g_wake" value="${gemini.wakeWords.joinToString(", ")}" placeholder="Голосовые команды вызова (через запятую)" />
    <input id="g_key" type="password" value="" placeholder="${if (gemini.apiKey.isNotBlank()) "🔒 Ключ Gemini сохранён (введите новый для замены)" else "API-ключ Gemini с телефона..."}" />
    <button class="sec" style="width:100%;" onclick="saveProf('gemini','g_wake','g_key','','')">💾 Сохранить и привязать Gemini</button>
  </div>

  <div class="card">
    <div class="title">2. ChatGPT / OpenAI (Позывной с пульта)</div>
    <div class="hint">Нажмите микрофон на пульте и скажите: <b>«Гриша, ...»</b> или свой позывной.</div>
    <input id="o_wake" value="${openai.wakeWords.joinToString(", ")}" placeholder="Голосовые команды вызова (через запятую)" />
    <input id="o_key" type="password" value="" placeholder="${if (openai.apiKey.isNotBlank()) "🔒 Ключ OpenAI сохранён (введите новый для замены)" else "API-ключ OpenAI (sk-...)"}" />
    <button class="sec" style="width:100%;" onclick="saveProf('openai','o_wake','o_key','','')">💾 Сохранить и привязать ChatGPT</button>
  </div>

  <div class="card">
    <div class="title">3. Свой ИИ (Groq / DeepSeek / Ollama)</div>
    <input id="c_wake" value="${custom.wakeWords.joinToString(", ")}" placeholder="Позывной (напр. джарвис)" />
    <input id="c_key" type="password" value="" placeholder="${if (custom.apiKey.isNotBlank()) "🔒 Ключ сохранён (введите новый для замены)" else "API-ключ"}" />
    <input id="c_model" value="${custom.model}" placeholder="Имя модели" />
    <input id="c_ep" value="${custom.endpoint}" placeholder="URL эндпоинта (https://...)" />
    <button class="sec" style="width:100%;" onclick="saveProf('custom','c_wake','c_key','c_model','c_ep')">💾 Сохранить свой ИИ</button>
  </div>

  <div id="st" style="color:#3fb950;font-size:14px;margin-bottom:14px;font-weight:600;">${aiManager.getSummaryStatus()}</div>

  <div class="card">
    <div class="title">📺 Свой M3U плейлист IPTV</div>
    <div class="hint">Вставьте ссылку на .m3u / .m3u8 плейлист — список каналов будет обновляться автоматически. Оставьте пустым, чтобы убрать.</div>
    <input id="iptv_url" value="${getIptvPlaylistUrl()}" placeholder="https://example.com/playlist.m3u8" />
    <button class="sec" style="width:100%;" onclick="saveIptv()">💾 Сохранить M3U плейлист</button>
  </div>

  <div class="card">
    <div class="title">📦 Бэкап и перенос профиля New Smart</div>
    <div class="hint">Переносит избранные приложения, каналы IPTV, город погоды, обои, AFR, таймер сна и ключи ИИ на другой ТВ за 10 секунд.</div>
    <div class="row">
      <button class="sec" onclick="window.location='/api/backup_export'">⬇️ Скачать .json</button>
      <button onclick="document.getElementById('bkp_file').click()">⬆️ Восстановить</button>
    </div>
    <input id="bkp_file" type="file" accept=".json,application/json" style="display:none;" onchange="importBackup(this)" />
  </div>

  <div class="card">
    <div class="title">🛠️ Облачная диагностика и ИИ-ремонт</div>
    <div class="hint">Сбор логов неисправностей ТВ (без API-ключей и паролей) и отправка в облачный агент GitHub.</div>
    <input id="diag_note" placeholder="Описание проблемы (необязательно)..." />
    <div class="row" style="margin-bottom:8px;">
      <button class="sec" onclick="window.location='/api/diagnostics'">⬇️ Скачать логи</button>
      <button onclick="sendDiag()">☁️ Отправить в облако</button>
    </div>
    <input id="diag_ep" value="${DiagnosticsReporter.getEndpointUrl(context)}" placeholder="URL Cloudflare Worker (https://.../report)" />
    <input id="diag_sec" type="password" value="" placeholder="${if (DiagnosticsReporter.getAppSecret(context).isNotBlank()) "🔒 Секрет настроен (введите новый для замены)" else "Секрет подписи (APP_SHARED_SECRET)"}" />
    <button class="dark" style="width:100%;" onclick="saveDiagCfg()">💾 Сохранить настройки облака</button>
  </div>

  <div class="card">
    <div class="title">🎬 Быстрый ввод с телефона и Пульт</div>
    <input id="q" placeholder="Фильм или команда для ТВ..." />
    <div class="row" style="margin-bottom:10px;">
      <button onclick="searchTv('lampa')">В Lampa</button>
      <button class="sec" onclick="searchTv('youtube')">В YouTube</button>
      <button class="dark" onclick="sendAi()">В ИИ ТВ</button>
    </div>
    <div class="dpad">
      <div></div><button class="dark" onclick="k('KEYCODE_DPAD_UP')">▲</button><div></div>
      <button class="dark" onclick="k('KEYCODE_DPAD_LEFT')">◀</button>
      <button class="sec" onclick="k('KEYCODE_DPAD_CENTER')">OK</button>
      <button class="dark" onclick="k('KEYCODE_DPAD_RIGHT')">▶</button>
      <button class="dark" onclick="k('KEYCODE_BACK')">Назад</button>
      <button class="dark" onclick="k('KEYCODE_DPAD_DOWN')">▼</button>
      <button class="dark" onclick="k('KEYCODE_HOME')">Домой</button>
    </div>
  </div>

<script>
function k(code){ fetch('/api/key',{method:'POST',body:JSON.stringify({key:code})}); }
function searchTv(target){
  const q=document.getElementById('q').value.trim();
  if(q) fetch('/api/search',{method:'POST',body:JSON.stringify({query:q,target})});
}
function sendAi(){
  const q=document.getElementById('q').value.trim();
  if(q) fetch('/api/ai_prompt',{method:'POST',body:JSON.stringify({prompt:q})});
}
function saveProf(id, wId, kId, mId, eId){
  const payload={
    id,
    wakeWords: document.getElementById(wId).value,
    apiKey: document.getElementById(kId).value,
    model: mId ? document.getElementById(mId).value : '',
    endpoint: eId ? document.getElementById(eId).value : ''
  };
  fetch('/api/sync_profile',{method:'POST',body:JSON.stringify(payload)})
    .then(r=>r.json())
    .then(d=>{ document.getElementById('st').innerText='✅ '+d.status; });
}
function saveIptv(){
  const url=document.getElementById('iptv_url').value.trim();
  fetch('/api/iptv_playlist',{method:'POST',body:JSON.stringify({url})})
    .then(r=>r.json())
    .then(d=>{ document.getElementById('st').innerText='✅ '+d.status; });
}
function importBackup(input){
  const f = input.files && input.files[0];
  if(!f) return;
  const reader = new FileReader();
  reader.onload = function(){
    fetch('/api/backup_import',{method:'POST',body:reader.result})
      .then(r=>r.json())
      .then(d=>{ document.getElementById('st').innerText=(d.ok?'✅ ':'⚠️ ')+d.status; })
      .catch(()=>{ document.getElementById('st').innerText='⚠️ Ошибка загрузки файла'; });
  };
  reader.readAsText(f, 'UTF-8');
  input.value='';
}
function sendDiag(){
  const note=document.getElementById('diag_note').value.trim();
  document.getElementById('st').innerText='⏳ Отправляю диагностику в облако...';
  fetch('/api/diagnostics_send',{method:'POST',body:JSON.stringify({note})})
    .then(r=>r.json())
    .then(d=>{ document.getElementById('st').innerText=d.status; })
    .catch(()=>{ document.getElementById('st').innerText='⚠️ Ошибка отправки диагностики'; });
}
function saveDiagCfg(){
  const endpoint=document.getElementById('diag_ep').value.trim();
  const secret=document.getElementById('diag_sec').value.trim();
  fetch('/api/diagnostics_config',{method:'POST',body:JSON.stringify({endpoint,secret,autoEnabled:true})})
    .then(r=>r.json())
    .then(d=>{ document.getElementById('st').innerText='✅ '+d.status; });
}
</script>
</body>
</html>
""".trimIndent()
    }

    companion object {
        private val SAFE_KEYCODE_REGEX = Regex("^(?:KEYCODE_[A-Z0-9_]{1,32}|\\d{1,4})$")

        /**
         * Разрешает только безопасные идентификаторы Android KeyEvent (например, KEYCODE_DPAD_UP или 23),
         * предотвращая инъекцию shell-команд в adbManager.executeShell("input keyevent ...").
         */
        internal fun sanitizeRemoteKeyCode(rawKey: String): String? {
            val normalized = rawKey.trim().uppercase(Locale.US)
            return if (SAFE_KEYCODE_REGEX.matches(normalized)) normalized else null
        }
    }
}