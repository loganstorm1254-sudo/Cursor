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
    )

    fun resolveColorName(raw: String): String? {
        val word = raw.lowercase().trim()
        if (map.containsKey(word)) return word
        aliases[word]?.let { return it }
        for (name in map.keys) {
            if (word.contains(name)) return name
        }
        return null
    }

    fun parseCommand(raw: String): Int? {
        var t = raw.lowercase()
            .replace(Regex("[.,!?]"), " ")
            .replace(Regex("""\bhey\s+robert\b"""), "hey robot")
            .replace(Regex("""\bhey\s+rowan\b"""), "hey robot")
            .replace(Regex("""\ba\s+robot\b"""), "hey robot")
            .replace(Regex("""\bok\s+robot\b"""), "hey robot")
            .replace(Regex("""\bokay\s+robot\b"""), "hey robot")
            .replace(Regex("""\bhi\s+robot\b"""), "hey robot")
            .replace(Regex("""\bice\s+"""), "eyes ")
            .replace(Regex("""\beye\s+"""), "eyes ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        val hasWake = Regex("""\bhey robot\b""").containsMatchIn(t)
        val eyesMatch = Regex("""\beyes?\s+(?:color\s+|colour\s+|to\s+)?([a-z]+)""").find(t)

        if (eyesMatch != null) {
            val name = resolveColorName(eyesMatch.groupValues[1]) ?: return null
            return map[name]
        }

        if (hasWake) {
            val after = t.substringAfter("hey robot", "").trim()
            for (bit in after.split(" ")) {
                val name = resolveColorName(bit) ?: continue
                return map[name]
            }
        }
        return null
    }
}
