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

    private val wake = Regex("""\b(hey|hi|okay|ok)\s+robot\b""")
    private val eyesColor = Regex("""\beyes?\s+(?:color\s+|to\s+)?([a-z]+)\b""")

    fun parseCommand(raw: String): Int? {
        val t = raw.lowercase()
            .replace(Regex("[.,!?]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (!wake.containsMatchIn(t)) return null
        val m = eyesColor.find(t) ?: return null
        return map[m.groupValues[1]]
    }
}
