package com.isaaceyes.app

/** Everything Isaac can do after a wake / remote call. */
sealed class EyeAction {
    data class ColorBoth(val name: String) : EyeAction()
    data class ColorSplit(val left: String, val right: String) : EyeAction()
    data class Mood(val name: String) : EyeAction()
    data class Scene(val name: String) : EyeAction()
    data class Look(val x: Float, val y: Float) : EyeAction() // -1..1
    data class Pulse(val on: Boolean) : EyeAction()
    object Stop : EyeAction()

    fun speakLine(): String = when (this) {
        is ColorBoth -> "eyes changed to $name"
        is ColorSplit -> "eyes changed to $left and $right"
        is Mood -> "mood $name"
        is Scene -> "scene $name"
        is Look -> "looking"
        is Pulse -> if (on) "pulse on" else "pulse off"
        Stop -> "stopped"
    }

    fun statusLine(): String = when (this) {
        is ColorBoth -> name
        is ColorSplit -> "$left|$right"
        is Mood -> "mood:$name"
        is Scene -> "scene:$name"
        is Look -> "look"
        is Pulse -> if (on) "pulse:on" else "pulse:off"
        Stop -> "stop"
    }
}
