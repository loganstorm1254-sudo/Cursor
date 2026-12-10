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

    val moods = setOf("angry", "happy", "sleepy")
    val scenes = setOf("alert", "idle", "scan")
    val modes = setOf("multi", "pulse", "heartbeat", "stop")

    val commandNames: List<String> =
        map.keys.toList() + listOf("multi") + moods.toList() + scenes.toList() +
            listOf("pulse", "heartbeat", "stop")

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
        "mad" to "angry",
        "upset" to "angry",
        "glad" to "happy",
        "tired" to "sleepy",
        "sleep" to "sleepy",
        "alarm" to "alert",
        "calm" to "idle",
        "search" to "scan",
        "scanning" to "scan",
    )

    fun resolveColorName(raw: String): String? {
        val word = raw.lowercase().trim()
        if (word == "multi") return "multi"
        if (map.containsKey(word)) return word
        aliases[word]?.let { mapped ->
            if (map.containsKey(mapped) || mapped == "multi") return mapped
        }
        return null
    }

    fun resolveToken(raw: String): String? {
        val word = raw.lowercase().trim()
        if (word in moods || word in scenes || word in modes) return word
        aliases[word]?.let { return it }
        return resolveColorName(word)
    }

    fun normalizeSpeech(raw: String): String {
        return raw.lowercase()
            .replace(Regex("[.,!?]"), " ")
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
            .replace(Regex("""\sheart\s*beat\b"""), " heartbeat ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    /**
     * Only accepts wake: "whiskey eyes …"
     * Colors, split colors, moods, scenes, pulse, stop.
     */
    fun parseCommand(raw: String): EyeAction? {
        val t = normalizeSpeech(raw)
        if (!Regex("""\bwhiskey\b""").containsMatchIn(t)) return null

        val after = t.substringAfter("whiskey eyes", missingDelimiterValue = "")
            .trim()
            .takeIf { it.isNotEmpty() && t.contains("whiskey eyes") }
            ?: return null

        val tokens = after.split(" ").filter { it.isNotBlank() }
        if (tokens.isEmpty()) return null

        val first = resolveToken(tokens[0]) ?: return null
        when (first) {
            "stop" -> return EyeAction.Stop
            "pulse", "heartbeat" -> return EyeAction.Pulse(true)
            in moods -> return EyeAction.Mood(first)
            in scenes -> return EyeAction.Scene(first)
            "multi" -> return EyeAction.ColorBoth("multi")
        }

        val color1 = resolveColorName(first) ?: return null
        if (tokens.size >= 2) {
            val second = resolveToken(tokens[1])
            val color2 = second?.let { resolveColorName(it) }
            if (color2 != null && color2 != "multi" && color1 != "multi") {
                return EyeAction.ColorSplit(color1, color2)
            }
        }
        return EyeAction.ColorBoth(color1)
    }
}
