package com.lilybloom.music

import com.lilybloom.music.ui.components.SUPPORTED_LANGUAGES
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Every language the app offers must translate every key in values/strings.xml,
 * in the app module, sharedUi and wear alike, with placeholders and plural
 * categories intact. No English fallback: a missing key fails here.
 */
@RunWith(Parameterized::class)
class LocaleStringsTest(private val tag: String) {

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun locales(): List<String> = SUPPORTED_LANGUAGES.map { it.tag }.filter { it != "en" }

        private val repoRoot: File by lazy {
            var dir = File(".").canonicalFile
            while (!File(dir, "sharedUi/src/commonMain/composeResources").exists()) {
                dir = dir.parentFile ?: break
            }
            dir
        }

        /** Resource root per module. */
        private val modules: Map<String, File> by lazy {
            mapOf(
                "app" to File(repoRoot, "app/src/main/res"),
                "sharedUi" to File(repoRoot, "sharedUi/src/commonMain/composeResources"),
                "wear" to File(repoRoot, "wearos/src/main/res"),
            )
        }

        private fun parse(file: File): Document =
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)

        /** One resource entry: its kind plus text, plural items or array items. */
        private data class Entry(
            val kind: String,
            val text: String = "",
            val items: Map<String, String> = emptyMap(),
            val arrayItems: List<String> = emptyList(),
        )

        /** Translatable entries only: `translatable="false"` entries are excluded. */
        private fun entries(doc: Document): Map<String, Entry> {
            val result = mutableMapOf<String, Entry>()
            for (tagName in listOf("string", "plurals", "string-array")) {
                val nodes = doc.getElementsByTagName(tagName)
                for (i in 0 until nodes.length) {
                    val element = nodes.item(i) as Element
                    if (element.getAttribute("translatable") == "false") continue
                    val name = element.getAttribute("name")
                    if (name.isEmpty()) continue
                    result[name] = when (tagName) {
                        "string" -> Entry(tagName, text = element.textContent.orEmpty())
                        "plurals" -> Entry(
                            tagName,
                            items = (0 until element.childNodes.length)
                                .mapNotNull { element.childNodes.item(it) as? Element }
                                .filter { it.tagName == "item" }
                                .associate { it.getAttribute("quantity") to it.textContent.orEmpty() },
                        )
                        else -> Entry(
                            tagName,
                            arrayItems = (0 until element.childNodes.length)
                                .mapNotNull { element.childNodes.item(it) as? Element }
                                .filter { it.tagName == "item" }
                                .map { it.textContent.orEmpty() },
                        )
                    }
                }
            }
            return result
        }

        private val baseEntries: Map<String, Map<String, Entry>> by lazy {
            modules.mapValues { (_, resDir) -> entries(parse(File(resDir, "values/strings.xml"))) }
        }

        private val placeholderRegex = Regex("%(?:\\d+\\$)?[dsf%]|%d|%s")

        private fun placeholders(text: String): List<String> =
            placeholderRegex.findAll(text).map { it.value }.sorted().toList()

        /** App language tags are BCP-47 while Android resource directories use qualifiers. */
        internal fun tagToQualifier(tag: String, module: String = "app"): String = when (tag) {
            "zh-CN" -> "zh"
            "zh-TW" -> "zh-rTW"
            "zh-HK" -> "zh-rHK"
            // sharedUi uses the modern code, app and wear the legacy one.
            "id" -> if (module == "sharedUi") "id" else "in"
            else -> tag
        }

        /** Plural categories a locale must provide. */
        private fun requiredQuantities(tag: String): Set<String> = when (tag) {
            // CLDR categories per offered language.
            "ar" -> setOf("zero", "one", "two", "few", "many", "other")
            "pl", "ru" -> setOf("one", "few", "many", "other")
            "es", "fr", "it", "pt" -> setOf("one", "many", "other")
            "de", "hi", "nl", "sv", "tr" -> setOf("one", "other")
            else -> setOf("other")
        }
    }

    @Test
    fun strings_containsAllBaseKeys() {
        for ((module, resDir) in modules) {
            val qualifier = tagToQualifier(tag, module)
            val localeFile = File(resDir, "values-$qualifier/strings.xml")
            assertTrue(
                "$module values-$qualifier/strings.xml must exist (for language tag $tag)",
                localeFile.exists(),
            )

            val base = baseEntries.getValue(module)
            val locale = entries(parse(localeFile))
            val missingKeys = base.keys - locale.keys
            assertTrue(
                "$module values-$qualifier/strings.xml (language $tag) is missing " +
                    "${missingKeys.size} keys from values/strings.xml: $missingKeys",
                missingKeys.isEmpty(),
            )
        }
    }

    @Test
    fun strings_placeholdersAndPluralsValid() {
        val problems = mutableListOf<String>()
        for ((module, resDir) in modules) {
            val qualifier = tagToQualifier(tag, module)
            val localeFile = File(resDir, "values-$qualifier/strings.xml")
            if (!localeFile.exists()) continue
            val base = baseEntries.getValue(module)
            val locale = entries(parse(localeFile))
            for ((name, baseEntry) in base) {
                val localeEntry = locale[name] ?: continue
                if (localeEntry.kind != baseEntry.kind) {
                    problems += "$module/$name kind ${localeEntry.kind} != ${baseEntry.kind}"
                    continue
                }
                when (baseEntry.kind) {
                    "string" -> if (placeholders(baseEntry.text) != placeholders(localeEntry.text)) {
                        problems += "$module/$name placeholders ${placeholders(localeEntry.text)}" +
                            " != base ${placeholders(baseEntry.text)}"
                    }
                    "string-array" -> {
                        if (localeEntry.arrayItems.size != baseEntry.arrayItems.size) {
                            problems += "$module/$name array size ${localeEntry.arrayItems.size}" +
                                " != base ${baseEntry.arrayItems.size}"
                        } else {
                            baseEntry.arrayItems.zip(localeEntry.arrayItems)
                                .forEachIndexed { index, (b, l) ->
                                    if (placeholders(b) != placeholders(l)) {
                                        problems += "$module/$name[$index] placeholders differ"
                                    }
                                }
                        }
                    }
                    "plurals" -> {
                        val required = requiredQuantities(tag)
                        if (!localeEntry.items.keys.containsAll(required)) {
                            problems += "$module/$name quantities ${localeEntry.items.keys}" +
                                " missing ${required - localeEntry.items.keys}"
                        }
                        val reference = placeholders(baseEntry.items["other"].orEmpty())
                        for ((quantity, text) in localeEntry.items) {
                            if (placeholders(text) != reference) {
                                problems += "$module/$name:$quantity placeholders" +
                                    " ${placeholders(text)} != base $reference"
                            }
                        }
                    }
                }
            }
        }
        assertTrue(
            "Placeholder/plural problems for language $tag:\n" + problems.joinToString("\n"),
            problems.isEmpty(),
        )
    }
}
