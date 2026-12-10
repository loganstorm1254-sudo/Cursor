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

    /** All spoken color words, including animated modes. */
    val commandNames: List<String> = map.keys.toList() + listOf("rainbow")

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
        "rain bow" to "rainbow",
        "rainbo" to "rainbow",
        "rainboe" to "rainbow",
    )

    fun resolveColorName(raw: String): String? {
        val word = raw.lowercase().trim()
        if (word == "rainbow") return "rainbow"
        if (map.containsKey(word)) return word
        aliases[word]?.let { return it }
        for (name in commandNames) {
            if (word.contains(name)) return name
        }
        return null
    }

    /**
     * Only accepts: "whiskey eyes {color}".
     * Returns canonical color/mode name, or null.
     */
    fun parseCommand(raw: String): String? {
        var t = raw.lowercase()
            .replace(Regex("[.,!?]"), " ")
            // Common ASR mangling of "whiskey"
            .replace(Regex("""\bwhisky\b"""), "whiskey")
            .replace(Regex("""\bwhisk\s*e+\b"""), "whiskey")
            .replace(Regex("""\bwisky\b"""), "whiskey")
            .replace(Regex("""\bwiskey\b"""), "whiskey")
            .replace(Regex("""\bwhiskeyy\b"""), "whiskey")
            .replace(Regex("""\bice\s+"""), "eyes ")
            .replace(Regex("""\beye\s+"""), "eyes ")
            .replace(Regex("""\brain\s+bow\b"""), "rainbow")
            .replace(Regex("""\s+"""), " ")
            .trim()

        val m = Regex("""\bwhiskey\s+eyes\s+([a-z]+)""").find(t) ?: return null
        return resolveColorName(m.groupValues[1])
    }
}
