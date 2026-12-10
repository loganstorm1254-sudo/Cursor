package com.isaaceyes.app

import android.graphics.Color

object EyeColors {
    val map: Map<String, Int> = mapOf(
        "blue" to Color.parseColor("#3AA0FF"),
        "red" to Color.parseColor("#FF3B3B"),
        "green" to Color.parseColor("#2FD67B"),
        "yellow" to Color.parseColor("#FFD400"),
        "purple" to Color.parseColor("#A855FF"),
        "orange" to Color.parseColor("#FF8A1F"),
        "white" to Color.parseColor("#EEF3F8"),
        "cyan" to Color.parseColor("#22D3EE"),
        "pink" to Color.parseColor("#FF4F9A"),
        "teal" to Color.parseColor("#14B8A6"),
        "lime" to Color.parseColor("#A3E635"),
        "magenta" to Color.parseColor("#E879F9"),
        "gold" to Color.parseColor("#F5C518"),
        "navy" to Color.parseColor("#1E4FD6"),
        "sky" to Color.parseColor("#7DD3FC"),
        "violet" to Color.parseColor("#8B5CF6"),
        "coral" to Color.parseColor("#FF6F61"),
        "crimson" to Color.parseColor("#DC143C"),
        "amber" to Color.parseColor("#F59E0B"),
        "mint" to Color.parseColor("#5EEAD4"),
    )

    /** Spoken color/mode words after the wake phrase. */
    val commandNames: List<String> = map.keys.toList() + listOf("multi")

    private val aliases = mapOf(
        "blew" to "blue",
        "blu" to "blue",
        "read" to "red",
        "reed" to "red",
        "greene" to "green",
        "why" to "white",
        "yello" to "yellow",
        "purpl" to "purple",
        "teel" to "teal",
        "teale" to "teal",
        "majenta" to "magenta",
        "magento" to "magenta",
        "multicolor" to "multi",
        "multicolour" to "multi",
        "rainbow" to "multi",
    )

    fun resolveColorName(raw: String): String? {
        val word = raw.lowercase().trim()
        if (word == "multi") return "multi"
        if (map.containsKey(word)) return word
        aliases[word]?.let { return it }
        return null
    }

    /**
     * Only accepts: "whiskey eyes {color}".
     * Bare "eyes blue" / "eyes red" is rejected.
     */
    fun parseCommand(raw: String): String? {
        var t = raw.lowercase()
            .replace(Regex("[.,!?]"), " ")
            // ASR mangling of "whiskey"
            .replace(Regex("""\bwhisky\b"""), "whiskey")
            .replace(Regex("""\bwisky\b"""), "whiskey")
            .replace(Regex("""\bwiskey\b"""), "whiskey")
            .replace(Regex("""\bwhiskie\b"""), "whiskey")
            .replace(Regex("""\bwhiskee\b"""), "whiskey")
            .replace(Regex("""\bwhisk\s*e+\b"""), "whiskey")
            .replace(Regex("""\bwhisk\s+ey\b"""), "whiskey")
            .replace(Regex("""\bwhisk\s+key\b"""), "whiskey")
            .replace(Regex("""\bwith\s+key\b"""), "whiskey")
            .replace(Regex("""\bfrisky\b"""), "whiskey")
            .replace(Regex("""\brisky\b"""), "whiskey")
            .replace(Regex("""\bwhiskeyy\b"""), "whiskey")
            .replace(Regex("""\bice\s+"""), "eyes ")
            .replace(Regex("""\beye\s+"""), "eyes ")
            .replace(Regex("""\smulti\s*colou?r\b"""), " multi ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        // Hard require the wake word — "eyes blue" alone must never match.
        if (!Regex("""\bwhiskey\b""").containsMatchIn(t)) return null

        val m = Regex("""\bwhiskey\s+eyes\s+([a-z]+)""").find(t) ?: return null
        return resolveColorName(m.groupValues[1])
    }
}
