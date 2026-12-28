package moe.megurine.music.music.lyrics

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.charset.Charset
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.megurine.music.MegurineApp
import moe.megurine.music.music.Song
import moe.megurine.music.music.api.HttpClient
import okhttp3.MediaType
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

data class LyricoCandidate(
    val platform: String,
    val title: String,
    val artist: String,
    val album: String,
    val payload: String,
) {
    val subtitle: String get() = if (album.isBlank()) artist else "$artist - $album"
}

object LyricoRuntime {
    private const val CALL_TIMEOUT_MS = 45_000L
    private const val LOAD_TIMEOUT_MS = 25_000L
    private const val SHIM_ASSET = "plugin.js"
    private const val JS_BRIDGE = "LyricoHost"
    private const val SEARCH_PAGE_SIZE = 20
    private const val DEFAULT_CONNECT_MS = 15_000
    private const val DEFAULT_READ_MS = 20_000
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"
    private const val MODULE_PREFIX = "https://lyrico.local/__lyrico__/"
    private const val MODULE_MIME = "application/javascript"
    private const val MAX_MODULE_BYTES = 4L * 1024L * 1024L
    private const val LOG_TAG = "Lyrico/"

    private val seq = AtomicLong(0L)
    private val pending = ConcurrentHashMap<String, CompletableDeferred<String?>>()
    private val loadedKeys = ConcurrentHashMap.newKeySet<String>()
    private val pluginDirs = ConcurrentHashMap<String, File>()
    private val mutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var webView: WebView? = null

    private var pageReady = CompletableDeferred<Unit>()

    private val hostApis: List<String> = listOf(
        "i18n.getLocale",
        "i18n.t",
        "app.info",
        "app.userAgent",
        "runtime.info",
        "cache.get",
        "cache.set",
        "cache.remove",
        "cache.clear",
        "crypto.md5",
        "crypto.aesEcbPkcs5EncryptBase64",
        "crypto.aesEcbPkcs5EncryptHex",
        "crypto.aesEcbPkcs5DecryptBase64ToText",
        "base64.encodeText",
        "base64.decodeText",
        "base64.dropBytes",
        "base64.decodeBytes",
        "base64.encodeBytes",
        "base64.encodeUrlText",
        "base64.decodeUrlText",
        "base64.encodeUrlBytes",
        "base64.decodeUrlBytes",
        "base64.toUrl",
        "base64.fromUrl",
        "bytes.xor",
        "bytes.xorBase64",
        "compression.inflateBytesToText",
        "compression.inflateBase64ToText",
        "http.getText",
        "http.postText",
        "http.postBytes",
        "http.get",
        "http.post",
        "http.getBytes",
        "http.postBytesResponse",
        "xml.getRootAttributes",
        "xml.findElements",
        "xml.replaceChildrenByAttr",
        "xml.removeElements",
        "log.debug",
        "log.warn",
        "log.error",
    ).sorted()

    private val runtimeInfoJson: String by lazy {
        val apis = JSONArray()
        hostApis.forEach { apis.put(it) }
        JSONObject()
            .put("pluginApiVersion", LyricoPlatforms.PLUGIN_API_VERSION)
            .put("hostApiVersion", LyricoPlatforms.HOST_API_VERSION)
            .put("supportedScriptTypes", JSONArray(listOf("script", "module")))
            .put("engine", "webview")
            .put("engineVersion", runCatching { WebView.getCurrentWebViewPackage()?.versionName }.getOrNull().orEmpty())
            .put("supportedHostApis", apis)
            .toString()
    }

    suspend fun search(plugin: LyricoPlugin, song: Song): List<LyricoCandidate> {
        if (!plugin.supports("searchSongs")) {
            if (!plugin.supports("getLyrics")) return emptyList()
            return listOf(localCandidate(plugin, song))
        }
        val keyword = listOf(song.name, song.artistText)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
        if (keyword.isBlank()) return emptyList()
        mutex.lock()
        try {
            if (!ensureLoaded(plugin)) return emptyList()
            val request = JSONObject()
                .put("keyword", keyword)
                .put("page", 1)
                .put("pageSize", SEARCH_PAGE_SIZE)
                .put("separator", "/")
                .put("metadata", false)
                .put("config", JSONObject(plugin.config))
            val raw = call(plugin.id, "searchSongs", request) ?: return emptyList()
            val array = parseArray(raw, listOf("items", "results", "songs", "data")) ?: return emptyList()
            val result = ArrayList<LyricoCandidate>(array.length())
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val payload = normalizeSong(item)
                val title = payload.optString("title").trim()
                if (title.isBlank()) continue
                result += LyricoCandidate(
                    platform = plugin.platform,
                    title = title,
                    artist = payload.optString("artist").trim(),
                    album = payload.optString("album").trim(),
                    payload = payload.toString(),
                )
            }
            return result
        } finally {
            mutex.unlock()
        }
    }

    suspend fun lyrics(plugin: LyricoPlugin, candidate: LyricoCandidate): LyricResult? {
        if (!plugin.supports("getLyrics")) return null
        mutex.lock()
        try {
            if (!ensureLoaded(plugin)) return null
            val request = JSONObject()
                .put("song", JSONObject(candidate.payload))
                .put("page", 1)
                .put("pageSize", 5)
                .put("separator", "/")
                .put("config", JSONObject(plugin.config))
            val raw = call(plugin.id, "getLyrics", request) ?: return null
            val array = parseArray(raw, listOf("items", "results", "candidates")) ?: return null
            var best: LyricResult? = null
            var bestScore = Int.MIN_VALUE
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val result = runCatching { LyricoLyrics.toResult(item) }.getOrNull() ?: continue
                val score = candidateScore(item, candidate)
                if (best == null || score > bestScore) {
                    best = result
                    bestScore = score
                }
            }
            return best
        } finally {
            mutex.unlock()
        }
    }

    fun reset() {
        loadedKeys.clear()
        pluginDirs.clear()
        pending.clear()
        val view = webView
        webView = null
        pageReady = CompletableDeferred()
        if (view != null) {
            mainHandler.post {
                val _ = runCatching {
                    view.stopLoading()
                    view.destroy()
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun ensureWebView(): WebView? = withContext(Dispatchers.Main) {
        webView ?: runCatching {
            val context = MegurineApp.instance.applicationContext
            val shim = runCatching {
                context.assets.open(SHIM_ASSET).bufferedReader().use { it.readText() }
            }.getOrDefault("")
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                settings.allowContentAccess = false
                settings.allowFileAccess = false
                @Suppress("DEPRECATION")
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(target: WebView?, loadedUrl: String?) {
                        val finish = {
                            if (target == webView) {
                                val _ = runCatching { if (pageReady.isActive) pageReady.complete(Unit) }
                            }
                        }
                        if (shim.isNotBlank()) {
                            evaluateJavascript(shim, { finish() })
                        } else {
                            finish()
                        }
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): WebResourceResponse? {
                        val url = request?.url?.toString() ?: return null
                        if (!url.startsWith(MODULE_PREFIX)) return null
                        return serveModule(url)
                    }
                }
                addJavascriptInterface(HostBridge(), JS_BRIDGE)
                loadDataWithBaseURL(
                    "https://lyrico.local/",
                    "<html><body></body></html>",
                    "text/html",
                    "utf-8",
                    null,
                )
            }
        }.getOrNull().also { webView = it }
    }

    private fun serveModule(url: String): WebResourceResponse {
        val missing = {
            WebResourceResponse(
                "text/plain",
                "utf-8",
                404,
                "Not Found",
                mapOf("Cache-Control" to "no-store"),
                ByteArrayInputStream(ByteArray(0)),
            )
        }
        val rest = url.removePrefix(MODULE_PREFIX).substringBefore('?').substringBefore('#')
        val parts = rest.split('/', limit = 3)
        if (parts.size < 3) return missing()
        val key = Uri.decode(parts[0]) + "/" + parts[1]
        val dir = pluginDirs[key] ?: return missing()
        val root = runCatching { dir.canonicalFile }.getOrNull() ?: return missing()
        val rel = Uri.decode(parts[2])
        val file = runCatching { File(root, rel).canonicalFile }.getOrNull() ?: return missing()
        if (!file.path.startsWith(root.path + File.separator) || !file.isFile) return missing()
        if (file.length() > MAX_MODULE_BYTES) return missing()
        val input = runCatching { FileInputStream(file) }.getOrNull() ?: return missing()
        return WebResourceResponse(
            MODULE_MIME,
            "utf-8",
            200,
            "OK",
            mapOf("Cache-Control" to "no-store", "Access-Control-Allow-Origin" to "*"),
            input,
        )
    }

    private fun jsString(raw: String): String = JSONObject.quote(raw)

    private suspend fun eval(script: String, timeoutMs: Long = CALL_TIMEOUT_MS): String? {
        val view = ensureWebView() ?: return null
        if (withTimeoutOrNull(timeoutMs) { pageReady.await() } == null) return null
        val callId = "ly_${seq.incrementAndGet()}"
        val deferred = CompletableDeferred<String?>()
        pending[callId] = deferred
        val full = buildString {
            append("(function(){var __id=").append(jsString(callId)).append(";")
            append("function __ok(v){try{").append(JS_BRIDGE)
                .append(".resolve(__id,JSON.stringify(v===undefined?null:v));}")
                .append("catch(e){").append(JS_BRIDGE).append(".resolve(__id,null);}}")
            append("function __err(e){try{if(").append(JS_BRIDGE).append(".log)")
                .append(JS_BRIDGE).append(".log('error','Lyrico',String(e&&e.stack||e));}")
                .append("catch(x){}").append(JS_BRIDGE).append(".resolve(__id,null);}")
            append("try{var __r=(").append(script).append(");")
            append("if(__r&&typeof __r.then==='function'){__r.then(__ok,__err);}")
            append("else{__ok(__r);}")
            append("}catch(e){__err(e);}})()")
        }
        withContext(Dispatchers.Main) { view.evaluateJavascript(full, null) }
        val result = try {
            withTimeoutOrNull(timeoutMs) { deferred.await() }
        } finally {
            pending.remove(callId)
        }
        if (result == null) Log.e(LOG_TAG + "Eval", "failed " + callId)
        return result
    }

    private suspend fun ensureLoaded(plugin: LyricoPlugin): Boolean {
        val key = plugin.id + "@" + plugin.versionCode
        if (key in loadedKeys) return true
        if (plugin.scriptType.equals("module", ignoreCase = true)) return loadModule(plugin, key)
        val bundle = runCatching { buildBundle(plugin) }.getOrNull() ?: return false
        val script = buildString {
            append("(function(){var __p=window.__lyricoPlatform(")
            append(jsString(plugin.id)).append(',')
            append(JSONObject(plugin.config).toString()).append(',')
            append(plugin.strings.runtimeJson().toString()).append(");")
            append("var __api=(function(Platform){\n")
            append(bundle)
            append("\nreturn {searchSongs:typeof searchSongs==='function'?searchSongs:null,")
            append("getLyrics:typeof getLyrics==='function'?getLyrics:null,")
            append("searchCovers:typeof searchCovers==='function'?searchCovers:null};})(__p);")
            append("window.__lyrico=window.__lyrico||{};")
            append("window.__lyrico[").append(jsString(plugin.id)).append("]=__api;")
            append("return !!(__api&&(__api.searchSongs||__api.getLyrics||__api.searchCovers));})()")
        }
        val ok = eval(script, LOAD_TIMEOUT_MS) == "true"
        if (ok) loadedKeys += key else Log.e(LOG_TAG + "Load", "failed " + plugin.id)
        return ok
    }

    private suspend fun loadModule(plugin: LyricoPlugin, key: String): Boolean {
        val entry = File(plugin.dir, plugin.entry)
        if (!entry.isFile) return false
        pluginDirs[plugin.id + "/" + plugin.versionCode] = plugin.dir
        val url = buildString {
            append(MODULE_PREFIX).append(plugin.id).append('/').append(plugin.versionCode).append('/')
            append(plugin.entry.trimStart('/').split('/').joinToString("/") { Uri.encode(it) })
        }
        val script = buildString {
            append("(function(){var __id=").append(jsString(plugin.id)).append(";")
            append("window.__lyricoPlatform(__id,")
            append(JSONObject(plugin.config).toString()).append(',')
            append(plugin.strings.runtimeJson().toString()).append(");")
            append("return import(").append(jsString(url)).append(").then(function(m){")
            append("var __api={searchSongs:typeof m.searchSongs==='function'?m.searchSongs:null,")
            append("getLyrics:typeof m.getLyrics==='function'?m.getLyrics:null,")
            append("searchCovers:typeof m.searchCovers==='function'?m.searchCovers:null};")
            append("if(!__api.searchSongs&&!__api.getLyrics&&!__api.searchCovers)")
                .append("throw new Error('plugin exports no callbacks');")
            append("window.__lyrico=window.__lyrico||{};")
            append("window.__lyrico[__id]=__api;return true;});})()")
        }
        val ok = eval(script, LOAD_TIMEOUT_MS) == "true"
        if (ok) loadedKeys += key else Log.e(LOG_TAG + "Load", "failed " + plugin.id)
        return ok
    }

    private suspend fun call(pluginId: String, method: String, request: JSONObject): String? {
        val script = buildString {
            append("(function(){var p=(window.__lyrico||{})[").append(jsString(pluginId)).append("];")
            append("if(!p||typeof p[").append(jsString(method)).append("]!=='function')return null;")
            append("return p[").append(jsString(method)).append("](").append(request.toString()).append(");})()")
        }
        val result = eval(script)
        if (result == null) Log.e(LOG_TAG + "Call", "failed " + pluginId + "/" + method)
        return result
    }

    private fun buildBundle(plugin: LyricoPlugin): String {
        val code = StringBuilder()
        if (plugin.scriptType.equals("module", ignoreCase = true)) {
            appendModule(plugin, File(plugin.dir, plugin.entry), HashSet(), code, 0)
            return stripModuleSyntax(code.toString())
        }
        plugin.includeDirs.forEach { include ->
            val dir = File(plugin.dir, include)
            if (!dir.isDirectory) return@forEach
            dir.walkTopDown()
                .filter { it.isFile && it.name.endsWith(".js") }
                .sortedBy { it.relativeTo(plugin.dir).invariantSeparatorsPath }
                .forEach { file -> code.append(file.readText()).append('\n') }
        }
        code.append(File(plugin.dir, plugin.entry).readText())
        return code.toString()
    }

    private fun appendModule(
        plugin: LyricoPlugin,
        file: File,
        visited: MutableSet<String>,
        out: StringBuilder,
        depth: Int,
    ) {
        if (depth > 8) return
        val path = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        if (!visited.add(path)) return
        val source = runCatching { file.readText() }.getOrNull() ?: return
        IMPORT_FROM.findAll(source).forEach { match ->
            val specifier = match.groupValues[1]
            if (specifier.startsWith("./") || specifier.startsWith("../")) {
                val target = File(file.parentFile, specifier)
                val resolved = runCatching { target.canonicalPath }.getOrNull() ?: return@forEach
                val root = runCatching { plugin.dir.canonicalPath }.getOrNull().orEmpty()
                if (resolved.startsWith(root)) appendModule(plugin, target, visited, out, depth + 1)
            }
        }
        out.append(source).append('\n')
    }

    private fun stripModuleSyntax(source: String): String {
        val builder = StringBuilder(source.length)
        var skipping = false
        source.lineSequence().forEach { line ->
            val trimmed = line.trimStart()
            if (skipping) {
                if (trimmed.contains("from ")) skipping = false
                return@forEach
            }
            if (IMPORT_LINE.containsMatchIn(trimmed)) {
                if (!trimmed.contains("from ")) skipping = true
                return@forEach
            }
            builder.append(line).append('\n')
        }
        return builder.toString()
            .replace(EXPORT_DEFAULT, "var __lyricoDefault = ")
            .replace(EXPORT_BLOCK, "")
            .replace(EXPORT_DECL) { it.groupValues[1] }
    }

    private fun parseArray(raw: String, keys: List<String>): JSONArray? {
        val value = runCatching { JSONTokener(raw).nextValue() }.getOrNull()
            ?: return runCatching { JSONArray(raw) }.getOrNull()
        return when (value) {
            is JSONArray -> value
            is String -> runCatching { JSONArray(value) }.getOrNull()
            is JSONObject -> {
                for (key in keys) value.optJSONArray(key)?.let { return it }
                null
            }
            else -> null
        }
    }

    private fun candidateScore(payload: JSONObject, candidate: LyricoCandidate): Int {
        val tags = payload.optJSONObject("tags") ?: return 0
        var score = 0
        val title = tags.optString("ti").trim().lowercase(Locale.ROOT)
        val wantedTitle = candidate.title.trim().lowercase(Locale.ROOT)
        if (title.isNotEmpty() && wantedTitle.isNotEmpty()) {
            if (title == wantedTitle) score += 6 else if (title.contains(wantedTitle) || wantedTitle.contains(title)) score += 3
        }
        val artist = tags.optString("ar").trim().lowercase(Locale.ROOT)
        val wantedArtist = candidate.artist.trim().lowercase(Locale.ROOT)
        if (artist.isNotEmpty() && wantedArtist.isNotEmpty()) {
            if (artist == wantedArtist) score += 3 else if (artist.contains(wantedArtist) || wantedArtist.contains(artist)) score += 1
        }
        val album = tags.optString("al").trim().lowercase(Locale.ROOT)
        val wantedAlbum = candidate.album.trim().lowercase(Locale.ROOT)
        if (album.isNotEmpty() && wantedAlbum.isNotEmpty() && album == wantedAlbum) score += 1
        if (tags.optString("date").isNotBlank()) score += 1
        return score
    }

    private fun normalizeSong(item: JSONObject): JSONObject {
        val copy = runCatching { JSONObject(item.toString()) }.getOrNull() ?: JSONObject()
        val title = firstString(copy, "title", "name", "songName")
        val artist = firstString(copy, "artist", "artists", "singer")
        val album = firstString(copy, "album", "albumName")
        val id = firstString(copy, "id", "songId", "trackId")
        val date = firstString(copy, "date", "year", "releaseDate", "release_date")
        if (copy.optString("title").isBlank() && title.isNotBlank()) copy.put("title", title)
        if (copy.optString("artist").isBlank() && artist.isNotBlank()) copy.put("artist", artist)
        if (copy.optString("album").isBlank() && album.isNotBlank()) copy.put("album", album)
        if (copy.optString("id").isBlank() && id.isNotBlank()) copy.put("id", id)
        if (copy.optString("date").isBlank() && date.isNotBlank()) copy.put("date", date)
        if (!copy.has("duration")) {
            val duration = firstNumber(copy, "duration", "durationMs", "duration_ms")
            if (duration != null) copy.put("duration", duration)
        }
        if (copy.optJSONObject("fields") == null) {
            copy.put(
                "fields",
                JSONObject()
                    .put("title", title)
                    .put("artist", artist)
                    .put("album", album)
                    .put("date", date),
            )
        }
        if (copy.optJSONObject("internal") == null) copy.put("internal", JSONObject())
        return copy
    }

    private fun localCandidate(plugin: LyricoPlugin, song: Song): LyricoCandidate {
        val artist = song.artistText
        val payload = JSONObject()
            .put("id", "local-song")
            .put("title", song.name)
            .put("artist", artist)
            .put("album", song.album)
            .put("duration", song.durationMs)
            .put("date", "")
            .put("pluginId", plugin.id)
            .put(
                "fields",
                JSONObject()
                    .put("title", song.name)
                    .put("artist", artist)
                    .put("album", song.album),
            )
            .put("internal", JSONObject())
        return LyricoCandidate(plugin.platform, song.name, artist, song.album, payload.toString())
    }

    private fun firstString(obj: JSONObject, vararg keys: String): String {
        for (key in keys) {
            if (!obj.has(key) || obj.isNull(key)) continue
            when (val value = obj.opt(key)) {
                is String -> if (value.isNotBlank()) return value
                is Number, is Boolean -> return value.toString()
                is JSONArray -> {
                    val joined = (0 until value.length()).mapNotNull { index ->
                        when (val entry = value.opt(index)) {
                            is String -> entry
                            is JSONObject -> entry.optString("name")
                                .ifBlank { entry.optString("title") }
                                .ifBlank { entry.optString("value") }
                            else -> ""
                        }.ifBlank { null }
                    }.joinToString("/")
                    if (joined.isNotBlank()) return joined
                }
            }
        }
        return ""
    }

    private fun firstNumber(obj: JSONObject, vararg keys: String): Long? {
        for (key in keys) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val value = obj.opt(key)
            val number = when (value) {
                is Number -> value.toLong()
                is String -> value.trim().toLongOrNull() ?: value.trim().toDoubleOrNull()?.toLong()
                else -> null
            }
            if (number != null) return number
        }
        return null
    }

    private fun appPackageInfo(): android.content.pm.PackageInfo {
        val context = MegurineApp.instance
        return context.packageManager.getPackageInfo(context.packageName, 0)
    }

    class HostBridge {
        @JavascriptInterface
        fun resolve(callId: String, json: String?) {
            pending.remove(callId)?.let { deferred ->
                val _ = runCatching { if (deferred.isActive) deferred.complete(json) }
            }
        }

        @JavascriptInterface
        fun log(level: String, tag: String, message: String) {
            val t = LOG_TAG + tag.take(40)
            when (level.lowercase(Locale.ROOT)) {
                "warn" -> Log.w(t, message)
                "error" -> Log.e(t, message)
                else -> Log.d(t, message)
            }
        }

        @JavascriptInterface
        fun appVersion(): String = runCatching { appPackageInfo().versionName.orEmpty() }.getOrDefault("")

        @JavascriptInterface
        fun appVersionCode(): Long = runCatching {
            val info = appPackageInfo()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        }.getOrDefault(0L)

        @JavascriptInterface
        fun userAgent(): String = UA

        @JavascriptInterface
        fun runtimeInfo(): String = runtimeInfoJson

        @JavascriptInterface
        fun md5(text: String): String = hexOf(
            MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8)),
        )

        @JavascriptInterface
        fun aesEncrypt(text: String, key: String, hex: Boolean): String = runCatching {
            val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"))
            val encrypted = cipher.doFinal(text.toByteArray(Charsets.UTF_8))
            if (hex) hexOf(encrypted).uppercase(Locale.ROOT) else Base64.encodeToString(encrypted, Base64.NO_WRAP)
        }.getOrDefault("")

        @JavascriptInterface
        fun aesDecrypt(base64: String, key: String): String = runCatching {
            val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"))
            val decrypted = cipher.doFinal(Base64.decode(base64, Base64.DEFAULT))
            String(decrypted, Charsets.UTF_8)
        }.getOrDefault("")

        @JavascriptInterface
        fun inflate(base64: String): String = runCatching {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            inflateText(bytes) ?: ""
        }.getOrDefault("")

        @JavascriptInterface
        fun request(payload: String): String {
            val json = runCatching { JSONObject(payload) }.getOrNull()
                ?: return failure(-1, "bad request")
            val url = json.optString("url").trim()
            if (url.isBlank()) return failure(-1, "empty url")
            val method = json.optString("method").ifBlank { "GET" }.uppercase(Locale.ROOT)
            val binary = json.optBoolean("binary", false)
            val headers = json.optJSONObject("headers")
            val body = json.optString("body")
            val bodyBase64 = json.optString("bodyBase64")
            val follow = json.optBoolean("followRedirects", true)
            val connectMs = json.optInt("connectTimeoutMs", 0).takeIf { it > 0 } ?: DEFAULT_CONNECT_MS
            val readMs = json.optInt("readTimeoutMs", 0).takeIf { it > 0 } ?: DEFAULT_READ_MS
            val builder = Request.Builder().url(url)
            var declaredType = ""
            val names = headers?.names()
            if (names != null) {
                for (index in 0 until names.length()) {
                    val name = names.optString(index)
                    val value = headers.optString(name)
                    if (name.equals("Accept-Encoding", true)) continue
                    if (name.equals("Content-Length", true)) continue
                    if (name.equals("Content-Type", true)) {
                        declaredType = value
                        continue
                    }
                    builder.header(name, value)
                }
            }
            val mediaType = mediaTypeOf(json.optString("contentType").ifBlank { declaredType })
                ?: defaultMediaType(body, bodyBase64.isNotBlank())
            val requestBody = if (method == "GET" || method == "HEAD") {
                null
            } else {
                val data = if (bodyBase64.isNotBlank()) {
                    Base64.decode(bodyBase64, Base64.DEFAULT)
                } else {
                    body.toByteArray(Charsets.UTF_8)
                }
                okhttp3.RequestBody.create(mediaType, data)
            }
            return runCatching {
                builder.method(method, requestBody)
                HttpClient.clientFor(connectMs, readMs, readMs)
                    .newBuilder()
                    .followRedirects(follow)
                    .followSslRedirects(follow)
                    .build()
                    .newCall(builder.build())
                    .execute()
                    .use { response ->
                        val result = JSONObject()
                            .put("code", response.code())
                            .put("message", response.message())
                            .put("headers", headerJson(response))
                        val bytes = response.body()?.bytes() ?: ByteArray(0)
                        if (binary) {
                            result.put("body", "")
                            result.put("bodyBase64", Base64.encodeToString(bytes, Base64.NO_WRAP))
                        } else {
                            result.put("body", decodeBody(bytes, response.header("Content-Type")))
                            result.put("bodyBase64", "")
                        }
                        result.toString()
                    }
            }.getOrElse { failure(-1, it.message.orEmpty()) }
        }
    }

    private fun failure(code: Int, message: String): String = JSONObject()
        .put("code", code)
        .put("message", message)
        .put("headers", JSONObject())
        .put("body", "")
        .put("bodyBase64", "")
        .toString()

    private fun headerJson(response: okhttp3.Response): JSONObject {
        val headers = JSONObject()
        val source = response.headers()
        source.names().forEach { name ->
            val values = source.values(name)
            if (values.size > 1) {
                headers.put(name.lowercase(), JSONArray(values))
            } else {
                headers.put(name.lowercase(), values.firstOrNull().orEmpty())
            }
        }
        return headers
    }

    private fun mediaTypeOf(raw: String): MediaType? =
        raw.takeIf { it.isNotBlank() }?.let { runCatching { MediaType.parse(it) }.getOrNull() }

    private fun defaultMediaType(body: String, binary: Boolean): MediaType? {
        if (binary) return MediaType.parse("application/octet-stream")
        val text = body.trimStart()
        if (text.startsWith("{") || text.startsWith("[")) {
            return MediaType.parse("application/json; charset=utf-8")
        }
        if (text.contains('=')) return MediaType.parse("application/x-www-form-urlencoded; charset=utf-8")
        return null
    }

    private fun decodeBody(bytes: ByteArray, contentType: String?): String {
        val charset = CHARSET_PATTERN.find(contentType.orEmpty())
            ?.groupValues?.getOrNull(1)?.trim('"', ' ', ';')
            ?.takeIf { it.isNotBlank() }
            ?.let { name -> runCatching { Charset.forName(name) }.getOrNull() }
            ?: Charsets.UTF_8
        return runCatching { String(bytes, charset) }.getOrDefault("")
    }

    private fun inflateText(bytes: ByteArray): String? {
        inflateWith(bytes, false)?.let { return it }
        return inflateWith(bytes, true)
    }

    private fun inflateWith(bytes: ByteArray, nowrap: Boolean): String? {
        val inflater = Inflater(nowrap)
        inflater.setInput(bytes)
        val out = ByteArrayOutputStream(bytes.size.coerceAtLeast(1024) * 2)
        val buffer = ByteArray(16 * 1024)
        return try {
            while (!inflater.finished()) {
                val read = inflater.inflate(buffer)
                if (read > 0) {
                    out.write(buffer, 0, read)
                    continue
                }
                if (inflater.needsDictionary()) return null
                if (inflater.needsInput()) break
            }
            if (out.size() == 0) null else String(out.toByteArray(), Charsets.UTF_8)
        } catch (_: Throwable) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun hexOf(bytes: ByteArray): String = buildString {
        bytes.forEach { byte -> append(((byte.toInt() and 0xff) + 0x100).toString(16).substring(1)) }
    }

    private val IMPORT_LINE = Regex("""^import\b""")
    private val IMPORT_FROM = Regex("""from\s*["']([^"']+)["']""")
    private val EXPORT_DEFAULT = Regex("""^([ \t]*)export\s+default\s+""", RegexOption.MULTILINE)
    private val EXPORT_BLOCK = Regex("""^[ \t]*export\s*\{[^}]*\}[ \t]*;?[ \t]*\n""", RegexOption.MULTILINE)
    private val EXPORT_DECL =
        Regex("""^([ \t]*)export\s+(?=(?:async\s+)?(?:function|const|let|var|class)\b)""", RegexOption.MULTILINE)
    private val CHARSET_PATTERN = Regex("""charset=([^;\s]+)""", RegexOption.IGNORE_CASE)
}
