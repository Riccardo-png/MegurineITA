package moe.megurine.music.music.lyrics

import java.io.File
import java.util.Locale
import org.json.JSONObject

class LyricoI18n private constructor(
    val locale: String,
    private val chain: List<Map<String, String>>,
) {
    fun text(value: String): String = when {
        value.startsWith("@@") -> value.substring(1)
        value.startsWith("@") -> lookup(value.substring(1)).orEmpty()
        else -> value
    }

    private fun lookup(key: String): String? = chain.firstNotNullOfOrNull { it[key] }

    fun runtimeJson(): JSONObject {
        val merged = JSONObject()
        chain.asReversed().forEach { map -> map.forEach { (key, value) -> merged.put(key, value) } }
        return JSONObject()
            .put("locale", locale)
            .put("resources", merged)
    }

    companion object {
        private const val MAX_RESOURCE_BYTES = 512L * 1024L

        val NONE = LyricoI18n("und", emptyList())

        fun load(root: File, spec: JSONObject?, preferences: List<String>): LyricoI18n {
            if (spec == null) return NONE
            val defaultLocale = spec.optString("defaultLocale").trim()
            val resources = spec.optJSONObject("resources") ?: return NONE
            val names = resources.keys().asSequence().toList()
            if (defaultLocale.isBlank() || defaultLocale !in names) return NONE
            val canonicalRoot = runCatching { root.canonicalFile }.getOrNull() ?: return NONE
            val catalogs = LinkedHashMap<String, Map<String, String>>()
            for (tag in names) {
                val path = resources.optString(tag).trim()
                val map = readResource(canonicalRoot, path) ?: continue
                catalogs[tag] = map
            }
            val defaults = catalogs[defaultLocale] ?: return NONE
            val selected = matchLocale(catalogs.keys, preferences) ?: defaultLocale
            val locale = Locale.forLanguageTag(selected)
            val parents = listOfNotNull(
                if (locale.country.isNotEmpty()) {
                    listOf(locale.language, locale.script).filter { it.isNotEmpty() }.joinToString("-")
                } else {
                    null
                },
                locale.language.takeIf { scriptOf(Locale.forLanguageTag(it)) == scriptOf(locale) },
            )
            val chain = (listOf(selected) + parents + defaultLocale)
                .distinct()
                .mapNotNull { tag ->
                    catalogs[tag] ?: catalogs.entries.firstOrNull { it.key.equals(tag, ignoreCase = true) }?.value
                }
            if (chain.none { it === defaults }) return LyricoI18n(selected, chain + defaults)
            return LyricoI18n(selected, chain)
        }

        private fun readResource(root: File, path: String): Map<String, String>? {
            if (path.isBlank() || path.startsWith("/") || path.contains('\\')) return null
            val segments = path.split('/')
            if (segments.any { it.isEmpty() || it == ".." || it == "." }) return null
            val file = runCatching { File(root, path).canonicalFile }.getOrNull() ?: return null
            val rootPath = root.toPath()
            if (!file.toPath().startsWith(rootPath) || !file.isFile || file.extension != "json") return null
            if (file.length() > MAX_RESOURCE_BYTES) return null
            val json = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return null
            val map = LinkedHashMap<String, String>()
            json.keys().forEach { key -> map[key] = json.optString(key) }
            return map
        }

        private fun matchLocale(available: Collection<String>, preferences: List<String>): String? {
            if (preferences.isEmpty()) return null
            val sorted = available.sorted()
            for (preference in preferences) {
                val wanted = Locale.forLanguageTag(preference.replace('_', '-'))
                if (wanted.language.isBlank()) continue
                val exact = sorted.firstOrNull { availableTag(it).equals(wanted.toLanguageTag(), ignoreCase = true) }
                if (exact != null) return exact
                val sameLanguage = sorted.filter { tag ->
                    val candidate = wantedTag(tag)
                    candidate.language == wanted.language && scriptOf(candidate) == scriptOf(wanted)
                }
                if (sameLanguage.isNotEmpty()) {
                    return sameLanguage.sortedWith(
                        compareBy<String> { wantedTag(it).country.isNotEmpty() }.thenBy { it },
                    ).first()
                }
            }
            return null
        }

        private fun availableTag(value: String): String = runCatching {
            Locale.Builder().setLanguageTag(value).build().toLanguageTag()
        }.getOrDefault(value)

        private fun wantedTag(value: String): Locale = Locale.forLanguageTag(value)

        private fun scriptOf(locale: Locale): String {
            if (locale.script.isNotEmpty()) return locale.script
            if (locale.language.equals("zh", ignoreCase = true)) {
                val country = locale.country.uppercase(Locale.ROOT)
                return if (country == "TW" || country == "HK" || country == "MO") "Hant" else "Hans"
            }
            return ""
        }
    }
}
