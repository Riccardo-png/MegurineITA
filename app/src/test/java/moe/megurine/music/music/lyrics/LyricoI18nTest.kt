package moe.megurine.music.music.lyrics

import java.io.File
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricoI18nTest {
    private fun withFixture(block: (File) -> Unit) {
        val root = File(System.getProperty("java.io.tmpdir")!!, "lyrico-i18n-${UUID.randomUUID()}")
        try {
            File(root, "locales").mkdirs()
            File(root, "locales/en.json").writeText(
                """{"plugin.name":"QQ Music","config.title":"Cover","shared":"en","only.deep":"fallback"}""",
            )
            File(root, "locales/zh-Hans.json").writeText(
                """{"plugin.name":"QQ音乐","config.title":"封面"}""",
            )
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }

    private fun spec() = JSONObject(
        """{"defaultLocale":"en","resources":{"en":"locales/en.json","zh-Hans":"locales/zh-Hans.json"}}""",
    )

    @Test
    fun matchesRegionPreferenceToScriptLocaleAndFallsBackToDefault() = withFixture { root ->
        val zh = LyricoI18n.load(root, spec(), listOf("zh-CN"))
        assertEquals("zh-Hans", zh.locale)
        assertEquals("QQ音乐", zh.text("@plugin.name"))
        assertEquals("en", zh.text("@shared"))
        assertEquals("@literal", zh.text("@@literal"))
        val runtime = zh.runtimeJson()
        assertEquals("zh-Hans", runtime.getString("locale"))
        assertEquals("QQ音乐", runtime.getJSONObject("resources").getString("plugin.name"))
        assertEquals("en", runtime.getJSONObject("resources").getString("shared"))
    }

    @Test
    fun matchesTraditionalAndEnglishPreferences() = withFixture { root ->
        assertEquals("en", LyricoI18n.load(root, spec(), listOf("zh-TW")).locale)
        assertEquals("en", LyricoI18n.load(root, spec(), listOf("en-US")).locale)
        assertEquals("zh-Hans", LyricoI18n.load(root, spec(), listOf("zh-Hans-CN")).locale)
        assertEquals("zh-Hans", LyricoI18n.load(root, spec(), listOf("zh_CN")).locale)
    }

    @Test
    fun noneWithoutI18nAndMissingKeysResolveEmpty() = withFixture { root ->
        val none = LyricoI18n.load(root, null, listOf("zh-CN"))
        assertEquals("und", none.locale)
        assertEquals("", none.text("@plugin.name"))
        assertEquals("plain", none.text("plain"))
        assertEquals("und", none.runtimeJson().getString("locale"))
        val zh = LyricoI18n.load(root, spec(), listOf("zh-CN"))
        assertEquals("", zh.text("@missing.key"))
    }
}
