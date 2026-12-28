package moe.megurine.music.music.lyrics

import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import moe.megurine.music.MegurineApp
import moe.megurine.music.music.api.HttpClient
import moe.megurine.music.music.store.AppCache
import okhttp3.HttpUrl
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

data class LyricoPlugin(
    val platform: String,
    val id: String,
    val name: String,
    val versionName: String,
    val versionCode: Int,
    val dir: File,
    val entry: String,
    val scriptType: String,
    val includeDirs: List<String>,
    val config: Map<String, String>,
    val capabilities: Set<String> = DEFAULT_CAPABILITIES,
    val strings: LyricoI18n = LyricoI18n.NONE,
) {
    val label: String get() = LyricoPlatforms.label(platform)

    fun supports(capability: String): Boolean = capability in capabilities

    companion object {
        val DEFAULT_CAPABILITIES = setOf("searchSongs", "getLyrics")
        val ALL_CAPABILITIES = setOf("searchSongs", "getLyrics", "searchCovers")
    }
}

data class LyricoState(
    val plugins: List<LyricoPlugin> = emptyList(),
    val versionName: String = "",
    val updatedAt: Long = 0L,
    val busy: Boolean = false,
    val failed: Boolean = false,
) {
    val installed: Boolean get() = plugins.isNotEmpty()
}

object LyricoPlatforms {
    const val QQ = "qq"
    const val NETEASE = "netease"
    const val KUGOU = "kugou"
    const val KUWO = "kuwo"
    const val QISHUI = "qishui"
    const val APPLE = "apple"

    const val PLUGIN_API_VERSION = 5
    const val HOST_API_VERSION = 5

    val ORDER = listOf(QQ, NETEASE, KUGOU, KUWO, QISHUI, APPLE)

    private val PLUGIN_IDS = mapOf(
        "com.qqmusic.source" to QQ,
        "com.neteasecloudmusic.source" to NETEASE,
        "com.kugou.source" to KUGOU,
        "com.kuwo.source" to KUWO,
        "com.sodamusic.source" to QISHUI,
        "com.applemusic.source" to APPLE,
    )

    private val LABELS = mapOf(
        QQ to "QQ",
        NETEASE to "NetEase",
        KUGOU to "KuGou",
        KUWO to "Kuwo",
        QISHUI to "Qishui",
        APPLE to "Apple Music",
    )

    fun platformOf(pluginId: String): String? = PLUGIN_IDS[pluginId.trim()]

    fun label(platform: String): String = LABELS[platform] ?: platform

    fun orderOf(platform: String): Int {
        val index = ORDER.indexOf(platform)
        return if (index < 0) ORDER.size else index
    }
}

object LyricoPlugins {
    private const val REPO = "https://github.com/Replica0110/Lyrico-Plugins"
    private const val DOWNLOAD_PATH = "/releases/download/"
    private const val LATEST_CATALOG = REPO + "/releases/latest/download/catalog.json"
    private const val RELEASES_API =
        "https://api.github.com/repos/Replica0110/Lyrico-Plugins/releases?per_page=5"
    private const val DIR = "lyrico_plugins"
    private const val TEMP_DIR = "lyrico_plugins.tmp"
    private const val META = "meta.json"
    private const val MANIFEST = "manifest.json"
    private const val MANIFEST_CATALOG = "catalog.json"
    private const val MAX_ENTRIES = 400
    private const val MAX_ENTRY_BYTES = 6 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 24 * 1024 * 1024
    private const val FETCH_TIMEOUT_MS = 30_000
    private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"
    private const val TAG_PATTERN = "/download/([^/]+)/"

    private val _state = MutableStateFlow(LyricoState())
    val state: StateFlow<LyricoState> = _state

    private val loadLock = Any()
    @Volatile private var loaded = false

    private data class PluginEntry(
        val id: String,
        val url: String,
        val sha256: String,
        val versionCode: Int,
        val versionName: String,
        val apiVersion: Int,
        val minHostApiVersion: Int,
        val size: Long,
    )

    private data class Catalog(val version: String, val entries: List<PluginEntry>)

    private class Fetched(val bytes: ByteArray, val tag: String, val url: String)

    private val root: File
        get() = File(MegurineApp.instance.filesDir, DIR).apply { if (!exists()) mkdirs() }

    private val tempRoot: File get() = File(MegurineApp.instance.filesDir, TEMP_DIR)

    fun preloadAsync() {
        if (loaded) return
        Thread({
            runCatching { load() }.let {}
        }, "lyrico-plugin-preload").start()
    }

    fun load() {
        if (loaded) return
        synchronized(loadLock) {
            if (loaded) return
            refresh()
            loaded = true
        }
    }

    fun plugins(): List<LyricoPlugin> {
        load()
        return _state.value.plugins
    }

    fun plugin(platform: String): LyricoPlugin? {
        load()
        return _state.value.plugins.firstOrNull { it.platform == platform }
    }

    fun reload() {
        loaded = false
        load()
    }

    fun clear() {
        AppCache.deleteDir(root)
        AppCache.deleteDir(tempRoot)
        loaded = false
        _state.value = LyricoState()
        LyricoRuntime.reset()
    }

    suspend fun downloadAll(): Boolean = withContext(Dispatchers.IO) {
        if (_state.value.busy) return@withContext false
        _state.update { it.copy(busy = true, failed = false) }
        var success = false
        try {
            AppCache.deleteDir(tempRoot)
            if (!tempRoot.mkdirs()) return@withContext false
            val catalog = resolveCatalog() ?: return@withContext false
            var installed = 0
            for (entry in catalog.entries) {
                val platform = LyricoPlatforms.platformOf(entry.id) ?: continue
                if (entry.apiVersion != LyricoPlatforms.PLUGIN_API_VERSION) continue
                if (entry.minHostApiVersion !in 1..LyricoPlatforms.HOST_API_VERSION) continue
                if (entry.size > MAX_TOTAL_BYTES) return@withContext false
                val fetched = fetch(entry.url) ?: return@withContext false
                if (entry.size > 0L && fetched.bytes.size.toLong() != entry.size) return@withContext false
                if (entry.sha256.isNotEmpty() && !entry.sha256.equals(sha256(fetched.bytes), ignoreCase = true)) {
                    return@withContext false
                }
                val target = File(tempRoot, platform)
                if (!unzip(fetched.bytes, target)) return@withContext false
                if (!verifyInstalled(target, entry)) return@withContext false
                installed++
            }
            if (installed == 0) return@withContext false
            val meta = JSONObject()
                .put("versionName", catalog.version.ifBlank { versionOf(tempRoot) })
                .put("updatedAt", System.currentTimeMillis())
            File(tempRoot, META).writeText(meta.toString())
            AppCache.deleteDir(root)
            if (!tempRoot.renameTo(root)) return@withContext false
            loaded = false
            refresh()
            LyricoRuntime.reset()
            success = _state.value.plugins.isNotEmpty()
            success
        } catch (_: Throwable) {
            false
        } finally {
            AppCache.deleteDir(tempRoot)
            _state.update { it.copy(busy = false, failed = !success) }
        }
    }

    private fun verifyInstalled(dir: File, entry: PluginEntry): Boolean {
        val manifest = runCatching { JSONObject(File(dir, MANIFEST).readText()) }.getOrNull() ?: return false
        if (manifest.optString("id").trim() != entry.id) return false
        if (entry.versionCode > 0 && manifest.optInt("versionCode", 0) != entry.versionCode) return false
        if (entry.versionName.isNotBlank() && manifest.optString("versionName").trim() != entry.versionName) return false
        if (manifest.optInt("apiVersion", 0) != LyricoPlatforms.PLUGIN_API_VERSION) return false
        if (manifest.optInt("minHostApiVersion", 1) != entry.minHostApiVersion) return false
        return true
    }

    private fun refresh() {
        val dir = root
        val plugins = ArrayList<LyricoPlugin>()
        dir.listFiles()?.forEach { child ->
            if (!child.isDirectory) return@forEach
            readPlugin(child)?.let { plugins += it }
        }
        val sorted = plugins.sortedBy { LyricoPlatforms.orderOf(it.platform) }
        val meta = runCatching {
            val file = File(dir, META)
            if (file.isFile) JSONObject(file.readText()) else null
        }.getOrNull()
        _state.update {
            it.copy(
                plugins = sorted,
                versionName = meta?.optString("versionName").orEmpty(),
                updatedAt = meta?.optLong("updatedAt", 0L) ?: 0L,
            )
        }
    }

    private fun readPlugin(dir: File): LyricoPlugin? {
        val manifest = runCatching { JSONObject(File(dir, MANIFEST).readText()) }.getOrNull() ?: return null
        val id = manifest.optString("id").trim()
        val platform = LyricoPlatforms.platformOf(id) ?: return null
        val minHost = manifest.optInt("minHostApiVersion", 1)
        if (manifest.optInt("apiVersion", 0) != LyricoPlatforms.PLUGIN_API_VERSION) return null
        if (minHost !in 1..LyricoPlatforms.HOST_API_VERSION) return null
        val scriptType = manifest.optString("scriptType").ifBlank { "script" }.lowercase(Locale.ROOT)
        if (scriptType != "script" && scriptType != "module") return null
        val entry = manifest.optString("entry").ifBlank { "source.js" }
        if (!File(dir, entry).isFile) return null
        val includeDirs = manifest.optJSONArray("includeDirs")?.let { array ->
            (0 until array.length()).mapNotNull { array.optString(it).trim().ifBlank { null } }
        }.orEmpty()
        val strings = LyricoI18n.load(dir, manifest.optJSONObject("i18n"), localePreferences())
        val name = strings.text(manifest.optString("name")).ifBlank { LyricoPlatforms.label(platform) }
        val capabilities = parseCapabilities(manifest.optJSONArray("capabilities"))
        val config = LinkedHashMap<String, String>()
        val fields = manifest.optJSONArray("configFields")
        if (fields != null) {
            for (index in 0 until fields.length()) {
                val field = fields.optJSONObject(index) ?: continue
                val key = field.optString("key").trim()
                if (key.isBlank()) continue
                if (field.optString("type").equals("markdown", ignoreCase = true)) continue
                config[key] = field.optString("defaultValue")
            }
        }
        return LyricoPlugin(
            platform = platform,
            id = id,
            name = name,
            versionName = manifest.optString("versionName").ifBlank { "0.0.0" },
            versionCode = manifest.optInt("versionCode", 0),
            dir = dir,
            entry = entry,
            scriptType = scriptType,
            includeDirs = includeDirs,
            config = config,
            capabilities = capabilities,
            strings = strings,
        )
    }

    private fun parseCapabilities(array: JSONArray?): Set<String> {
        if (array == null || array.length() == 0) return LyricoPlugin.DEFAULT_CAPABILITIES
        val parsed = LinkedHashSet<String>()
        for (index in 0 until array.length()) {
            val value = array.optString(index).trim()
            if (value in LyricoPlugin.ALL_CAPABILITIES) parsed += value
        }
        return parsed.ifEmpty { setOf("searchSongs") }
    }

    private fun localePreferences(): List<String> {
        val result = ArrayList<String>()
        val _ = runCatching {
            val locales = MegurineApp.instance.resources.configuration.locales
            for (index in 0 until locales.size()) result += locales[index].toLanguageTag()
        }
        val fallback = Locale.getDefault().toLanguageTag()
        if (fallback.isNotBlank()) result += fallback
        return result.distinct()
    }

    private fun versionOf(dir: File): String {
        val versions = dir.listFiles().orEmpty().mapNotNull { child ->
            if (!child.isDirectory) null else runCatching {
                JSONObject(File(child, MANIFEST).readText()).optString("versionName")
            }.getOrNull()
        }.filter { it.isNotBlank() }
        return versions.maxOrNull().orEmpty()
    }

    private fun resolveCatalog(): Catalog? {
        catalogAt(LATEST_CATALOG)?.let { return it }
        val tag = newestCatalogTag()
        if (tag.isNotBlank()) {
            return catalogAt(REPO + DOWNLOAD_PATH + tag + "/catalog.json")
        }
        return null
    }

    private fun catalogAt(url: String): Catalog? {
        val fetched = fetch(url) ?: return null
        val text = runCatching { String(fetched.bytes, Charsets.UTF_8) }.getOrNull() ?: return null
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
        val schema = root.optInt("schemaVersion", 1)
        if (schema > 1) return null
        val array = root.optJSONArray("plugins") ?: return null
        val entries = ArrayList<PluginEntry>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id").trim()
            val link = resolveDownloadUrl(fetched.url, item.optString("downloadUrl").trim())
            if (id.isBlank() || link.isBlank()) continue
            entries += PluginEntry(
                id = id,
                url = link,
                sha256 = item.optString("sha256").trim(),
                versionCode = item.optInt("versionCode", 0),
                versionName = item.optString("versionName").trim(),
                apiVersion = item.optInt("apiVersion", 5),
                minHostApiVersion = item.optInt("minHostApiVersion", 1),
                size = item.optLong("size", 0L),
            )
        }
        if (entries.isEmpty()) return null
        return Catalog(fetched.tag.ifBlank { releaseTag(url) }, entries)
    }

    private fun resolveDownloadUrl(base: String, link: String): String {
        if (link.isBlank()) return ""
        if (link.startsWith("http://", ignoreCase = true) || link.startsWith("https://", ignoreCase = true)) {
            return link
        }
        return HttpUrl.parse(base)?.resolve(link)?.toString().orEmpty()
    }

    private fun newestCatalogTag(): String {
        val fetched = fetch(RELEASES_API) ?: return ""
        val array = runCatching { JSONArray(String(fetched.bytes, Charsets.UTF_8)) }.getOrNull() ?: return ""
        for (index in 0 until array.length()) {
            val release = array.optJSONObject(index) ?: continue
            val assets = release.optJSONArray("assets") ?: continue
            val tag = release.optString("tag_name").trim()
            if (tag.isBlank()) continue
            val hasCatalog = (0 until assets.length()).any { assets.optJSONObject(it)?.optString("name") == MANIFEST_CATALOG }
            if (hasCatalog) return tag
        }
        return ""
    }

    private fun releaseTag(url: String): String {
        val value = Regex(TAG_PATTERN).find(url)?.groupValues?.getOrNull(1).orEmpty()
        return if (value.equals("latest", ignoreCase = true)) "" else value
    }

    private fun fetch(url: String): Fetched? = fetchOnce(url)

    private fun fetchOnce(url: String): Fetched? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "*/*")
            .build()
        HttpClient.clientFor(FETCH_TIMEOUT_MS, FETCH_TIMEOUT_MS, FETCH_TIMEOUT_MS)
            .newCall(request)
            .execute()
            .use { response ->
                if (response.isSuccessful) {
                    response.body()?.bytes()?.let { Fetched(it, tagOf(response), response.request().url().toString()) }
                } else {
                    null
                }
            }
    }.getOrNull()

    private fun tagOf(response: Response): String {
        var current: Response? = response
        while (current != null) {
            val tag = releaseTag(current.request().url().toString())
            if (tag.isNotBlank()) return tag
            current = current.priorResponse()
        }
        return ""
    }

    private fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return buildString {
            digest.forEach { byte -> append(((byte.toInt() and 0xff) + 0x100).toString(16).substring(1)) }
        }
    }

    private fun unzip(bytes: ByteArray, target: File): Boolean {
        val files = LinkedHashMap<String, ByteArray>()
        var total = 0L
        runCatching {
            ZipInputStream(bytes.inputStream()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name.replace('\\', '/')
                    if (!entry.isDirectory) {
                        if (name.contains("..")) return false
                        if (files.size >= MAX_ENTRIES) return false
                        val data = zip.readBytes()
                        if (data.size > MAX_ENTRY_BYTES) return false
                        total += data.size
                        if (total > MAX_TOTAL_BYTES) return false
                        files[name] = data
                    }
                    zip.closeEntry()
                }
            }
        }.getOrElse { return false }
        val manifestPath = files.keys.firstOrNull { it == MANIFEST || it.endsWith("/$MANIFEST") } ?: return false
        val prefix = manifestPath.removeSuffix(MANIFEST)
        if (!target.isDirectory && !target.mkdirs()) return false
        for ((name, data) in files) {
            if (!name.startsWith(prefix)) return false
            val relative = name.removePrefix(prefix)
            if (relative.isBlank()) continue
            val out = File(target, relative)
            val parent = out.parentFile
            if (parent != null && !parent.isDirectory && !parent.mkdirs()) return false
            if (!runCatching { out.writeBytes(data) }.isSuccess) return false
        }
        return File(target, MANIFEST).isFile
    }
}
