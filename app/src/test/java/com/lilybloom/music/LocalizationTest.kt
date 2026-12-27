package com.lilybloom.music

import com.lilybloom.music.data.LocaleTags
import com.lilybloom.music.ui.components.SUPPORTED_LANGUAGES
import com.lilybloom.music.ui.components.languageDisplayNameRes
import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.ui.icons.SfIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LocalizationTest {

    private val repoRoot: File by lazy {
        var dir = File(".").canonicalFile
        while (!File(dir, "sharedUi/src/commonMain/composeResources").exists()) {
            dir = dir.parentFile ?: break
        }
        dir
    }

    @Test
    fun supportedLanguages_containsVietnamese() {
        val viLanguage = SUPPORTED_LANGUAGES.firstOrNull { it.tag == "vi" }
        assertNotNull("Vietnamese language must be in SUPPORTED_LANGUAGES", viLanguage)
        assertEquals(R.string.vietnamese, viLanguage?.nameRes)
        assertEquals(R.string.vietnamese, languageDisplayNameRes("vi"))
    }

    @Test
    fun supportedLanguages_has21EntriesIncludingHongKongArabicDutch() {
        assertEquals(21, SUPPORTED_LANGUAGES.size)
        assertEquals(
            listOf(
                "en", "es", "fr", "de", "pl", "pt", "id", "hi", "ja", "ru",
                "zh-CN", "zh-TW", "zh-HK", "it", "tr", "th", "vi", "ko", "sv", "ar", "nl",
            ),
            SUPPORTED_LANGUAGES.map { it.tag },
        )
        val byTag = SUPPORTED_LANGUAGES.associateBy { it.tag }
        assertEquals(R.string.chinese_hong_kong, byTag["zh-HK"]?.nameRes)
        assertEquals(R.string.arabic, byTag["ar"]?.nameRes)
        assertEquals(R.string.dutch, byTag["nl"]?.nameRes)
    }

    @Test
    fun supportedLanguages_showEndonyms() {
        val byTag = SUPPORTED_LANGUAGES.associateBy { it.tag }
        assertEquals("English", byTag["en"]?.endonym)
        assertEquals("Bahasa Indonesia", byTag["id"]?.endonym)
        assertEquals("日本語", byTag["ja"]?.endonym)
        assertEquals("العربية", byTag["ar"]?.endonym)
        assertEquals("繁體中文（香港）", byTag["zh-HK"]?.endonym)
        assertTrue(SUPPORTED_LANGUAGES.all { it.endonym.isNotBlank() })
    }

    @Test
    fun resolveSystemTag_mapsToSupportedOrEnglish() {
        assertEquals("id", LocaleTags.resolveSystemTag(listOf("in-ID")))
        assertEquals("zh-HK", LocaleTags.resolveSystemTag(listOf("zh-Hant-HK")))
        assertEquals("ar", LocaleTags.resolveSystemTag(listOf("he-IL", "ar-EG")))
        assertEquals("en", LocaleTags.resolveSystemTag(listOf("he-IL", "ms-MY")))
        assertEquals("en", LocaleTags.resolveSystemTag(emptyList()))
    }

    @Test
    fun supportedLanguages_neverHebrew() {
        val tags = SUPPORTED_LANGUAGES.map { it.tag }
        assertFalse("Hebrew (he) must not return", "he" in tags)
        assertFalse("Legacy Hebrew (iw) must not return", "iw" in tags)
        for (resDir in listOf(
            File(repoRoot, "app/src/main/res"),
            File(repoRoot, "sharedUi/src/commonMain/composeResources"),
            File(repoRoot, "wearos/src/main/res"),
        )) {
            assertFalse(File(resDir, "values-he").exists())
            assertFalse(File(resDir, "values-iw").exists())
        }
    }

    @Test
    fun canonicalAppTag_keepsChineseVariantsDistinct() {
        assertEquals("zh-HK", LocaleTags.canonicalAppTag("zh-HK"))
        assertEquals("zh-HK", LocaleTags.canonicalAppTag("zh-MO"))
        assertEquals("zh-HK", LocaleTags.canonicalAppTag("zh-Hant-HK"))
        assertEquals("zh-TW", LocaleTags.canonicalAppTag("zh-TW"))
        assertEquals("zh-TW", LocaleTags.canonicalAppTag("zh-Hant"))
        assertEquals("zh-TW", LocaleTags.canonicalAppTag("zh-Hant-TW"))
        assertEquals("zh-CN", LocaleTags.canonicalAppTag("zh-CN"))
        assertEquals("zh-CN", LocaleTags.canonicalAppTag("zh-Hans"))
        assertEquals("zh-CN", LocaleTags.canonicalAppTag("zh"))
        assertNotEquals(
            LocaleTags.canonicalAppTag("zh-HK"),
            LocaleTags.canonicalAppTag("zh-TW"),
        )
    }

    @Test
    fun canonicalAppTag_legacyAndRegionalTags() {
        assertEquals("id", LocaleTags.canonicalAppTag("in"))
        assertEquals("id", LocaleTags.canonicalAppTag("in-ID"))
        assertEquals("ar", LocaleTags.canonicalAppTag("ar-EG"))
        assertEquals("nl", LocaleTags.canonicalAppTag("nl-NL"))
        assertEquals("en", LocaleTags.canonicalAppTag("en-US"))
        assertEquals("en", LocaleTags.canonicalAppTag(null))
        assertEquals("en", LocaleTags.canonicalAppTag("  "))
        // Hebrew is not an app language and must not come back via a legacy tag.
        assertEquals("en", LocaleTags.canonicalAppTag("he"))
        assertEquals("en", LocaleTags.canonicalAppTag("iw"))
    }

    @Test
    fun normalizeAppTag_stillCollapsesChineseForServices() {
        assertEquals("zh-Hant", LocaleTags.normalizeAppTag("zh-HK"))
        assertEquals("zh-Hant", LocaleTags.normalizeAppTag("zh-TW"))
        assertEquals("zh-Hans", LocaleTags.normalizeAppTag("zh-CN"))
    }

    @Test
    fun languageDisplayNameRes_resolvesCanonicalTags() {
        assertEquals(R.string.chinese_hong_kong, languageDisplayNameRes("zh-HK"))
        assertEquals(R.string.chinese_hong_kong, languageDisplayNameRes("zh-MO"))
        assertEquals(R.string.chinese_traditional, languageDisplayNameRes("zh-Hant"))
        assertEquals(R.string.chinese_simplified, languageDisplayNameRes("zh"))
        assertEquals(R.string.indonesian, languageDisplayNameRes("in"))
        assertEquals(R.string.arabic, languageDisplayNameRes("ar-EG"))
        assertEquals(R.string.dutch, languageDisplayNameRes("nl-NL"))
    }

    @Test
    fun localesConfig_matchesSupportedLanguages() {
        val localesConfigFile = File(repoRoot, "app/src/main/res/xml/locales_config.xml")
        assertTrue("locales_config.xml must exist", localesConfigFile.exists())

        val factory = DocumentBuilderFactory.newInstance()
        val builder = factory.newDocumentBuilder()
        val doc = builder.parse(localesConfigFile)
        val localeNodes = doc.getElementsByTagName("locale")

        val configuredLocales = mutableListOf<String>()
        for (i in 0 until localeNodes.length) {
            val node = localeNodes.item(i)
            val name = node.attributes.getNamedItem("android:name")?.nodeValue
            if (name != null) configuredLocales.add(name)
        }

        assertTrue("locales_config.xml must include 'vi'", configuredLocales.contains("vi"))

        for (lang in SUPPORTED_LANGUAGES) {
            assertTrue(
                "locales_config.xml must include '${lang.tag}'",
                configuredLocales.contains(lang.tag),
            )
        }
        assertFalse("locales_config.xml must not include 'he'", configuredLocales.contains("he"))
        assertFalse("locales_config.xml must not include 'iw'", configuredLocales.contains("iw"))
    }

    @Test
    fun resourceConfigurations_packageNewLocalesOnly() {
        val gradle = File(repoRoot, "app/build.gradle.kts").readText()
        val block = gradle.substringAfter("resourceConfigurations")
            .substringBefore(")")
        for (qualifier in listOf("\"ar\"", "\"nl\"", "\"zh-rHK\"")) {
            assertTrue("resourceConfigurations must include $qualifier", qualifier in block)
        }
        assertFalse("resourceConfigurations must not include he", "\"he\"" in block)
        assertFalse("resourceConfigurations must not include iw", "\"iw\"" in block)
    }

    @Test
    fun directionalIcons_autoMirrorForRtl() {
        // Compose mirrors autoMirror vectors in RTL (Arabic) without call-site flips.
        assertTrue(SfIcons.ArrowBack.autoMirror)
        assertTrue(SfIcons.ChevronRight.autoMirror)
        assertTrue(SfIcons.Open.autoMirror)
        assertTrue(LilyBloomIcons.ChevronRight.autoMirror)
    }
}
