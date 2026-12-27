package com.lilybloom.music.data

import java.util.Locale

/** Single place that knows zh-Hant / zh-Hans. */
object LocaleTags {
    const val ZH_HANT = "zh-Hant"
    const val ZH_HANS = "zh-Hans"
    const val ZH_TW_WIRE = "zh-TW"
    const val ZH_CN_WIRE = "zh-CN"

    /** Stored choice meaning the app follows the system language. */
    const val FOLLOW_SYSTEM = "system"

    /** The 21 app languages, canonical tags. */
    val SUPPORTED_APP_TAGS = setOf(
        "en", "es", "fr", "de", "pl", "pt", "id", "hi", "ja", "ru",
        "zh-CN", "zh-TW", "zh-HK", "it", "tr", "th", "vi", "ko", "sv", "ar", "nl",
    )

    /** Canonical tag when it is an app language, else null. */
    fun supportedAppTag(raw: String?): String? {
        val language = raw?.trim()?.replace('_', '-')
            ?.substringBefore('-')?.lowercase(Locale.ROOT)
        if (language.isNullOrBlank() || language == "he" || language == "iw") return null
        return canonicalAppTag(raw).takeIf { it in SUPPORTED_APP_TAGS }
    }

    /** First supported system language, else English. */
    fun resolveSystemTag(systemTags: List<String>): String =
        systemTags.firstNotNullOfOrNull { supportedAppTag(it) } ?: "en"

    /**
     * Canonical app-language identity. Unlike [normalizeAppTag], which deliberately
     * collapses Chinese variants for service requests, this keeps the three Chinese
     * app locales distinct: Hong Kong (including Macau), Taiwan and mainland China.
     * Script-only Traditional/Simplified tags resolve to Taiwan/mainland China, and
     * the legacy Indonesian code `in` resolves to `id`.
     */
    fun canonicalAppTag(raw: String?): String {
        val tag = raw?.trim()?.replace('_', '-')?.takeIf { it.isNotBlank() } ?: return "en"
        val subtags = tag.lowercase(Locale.ROOT).split('-').filter { it.isNotBlank() }
        val language = subtags.firstOrNull().orEmpty()
        if (language == "zh") {
            val rest = subtags.drop(1)
            return when {
                "hk" in rest || "mo" in rest -> "zh-HK"
                "tw" in rest -> ZH_TW_WIRE
                "cn" in rest || "sg" in rest || "my" in rest -> ZH_CN_WIRE
                "hant" in rest -> ZH_TW_WIRE
                else -> ZH_CN_WIRE
            }
        }
        return when (language) {
            "in" -> "id"
            "ji" -> "yi"
            // Hebrew is not an app language; never resurrect it through a legacy tag.
            "he", "iw" -> "en"
            else -> language.ifBlank { "en" }
        }
    }

    /** Normalize any incoming tag for services ("zh_TW", "zh-HK", "zh", "zh-Hant-TW"). */
    fun normalizeAppTag(raw: String?): String = when (canonicalAppTag(raw)) {
        "zh-HK", ZH_TW_WIRE -> ZH_HANT
        ZH_CN_WIRE -> ZH_HANS
        else -> canonicalAppTag(raw)
    }

    /** Full tag for the current device/app locale, script-preserving. */
    fun systemTag(): String = normalizeAppTag(Locale.getDefault().toLanguageTag())

    /** What YouTube Music wants as `hl` / Innertube context hl. */
    fun ytHl(appTag: String): String {
        val norm = normalizeAppTag(appTag)
        return when (norm) {
            ZH_HANT -> ZH_TW_WIRE
            ZH_HANS -> ZH_CN_WIRE
            else -> norm.substringBefore('-')
        }
    }

    /** Geo for Innertube context gl + InnerTubeX locale. */
    fun ytGl(appTag: String): String {
        return when (normalizeAppTag(appTag)) {
            ZH_HANT -> "TW"
            ZH_HANS -> "SG"
            else -> "US"
        }
    }

    /** The `gl` a search is ranked for, or null to send none. */
    fun ytSearchGl(appTag: String): String? = when (normalizeAppTag(appTag)) {
        ZH_HANT, ZH_HANS -> ytGl(appTag)
        else -> null
    }

    fun acceptLanguage(appTag: String): String {
        return when (normalizeAppTag(appTag)) {
            ZH_HANT -> "zh-TW,zh-Hant;q=0.9,zh;q=0.8,en-US;q=0.7,en;q=0.6"
            ZH_HANS -> "zh-CN,zh-Hans;q=0.9,zh;q=0.8,en-US;q=0.7,en;q=0.6"
            "en" -> "en-US,en;q=0.9"
            else -> {
                val base = normalizeAppTag(appTag).substringBefore('-')
                "$base,en-US;q=0.8,en;q=0.7"
            }
        }
    }

    /** What the lyrics endpoint wants as `tl`. */
    fun translationWireTarget(tag: String): String {
        val t = tag.trim().replace('_', '-')
        if (t.equals("zh-TW", ignoreCase = true) || t.equals("zh-Hant", ignoreCase = true)) return ZH_TW_WIRE
        if (t.equals("zh-CN", ignoreCase = true) || t.equals("zh-Hans", ignoreCase = true)) return ZH_CN_WIRE
        val norm = normalizeAppTag(t)
        return when (norm) {
            ZH_HANT -> ZH_TW_WIRE
            ZH_HANS -> ZH_CN_WIRE
            else -> t.ifBlank { "en" }
        }
    }

    /** Script-aware equality: zh-Hant != zh-Hans != zh, unlike base-language compare. */
    fun sameLanguageScriptAware(first: String, second: String): Boolean {
        fun canon(tag: String): String {
            val t = tag.trim().replace('_', '-')
            val lower = t.lowercase(Locale.ROOT)
            if (lower.startsWith("zh")) {
                if ("tw" in lower || "hant" in lower || "hk" in lower || "mo" in lower) return "zh-hant"
                if ("cn" in lower || "hans" in lower || "sg" in lower) return "zh-hans"
                return "zh"
            }
            return Locale.forLanguageTag(t).language.lowercase(Locale.ROOT).ifBlank { lower.substringBefore('-') }
        }
        return canon(first) == canon(second)
    }

    fun isChineseTag(tag: String): Boolean =
        tag.trim().replace('_', '-').lowercase(Locale.ROOT).startsWith("zh")
}
