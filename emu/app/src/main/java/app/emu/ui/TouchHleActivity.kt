package app.emu.ui

import org.libsdl.app.SDLActivity

/**
 * touchHLE 0.3.0 Android entry. The shipped libtouchHLE.so always opens its
 * own picker (SDL_main ignores argv), so the library stages one IPA into
 * touchHLE_apps first and this screen is that picker plus the game.
 */
class TouchHleActivity : SDLActivity() {
    override fun getLibraries(): Array<String> = arrayOf("SDL2", "touchHLE")
}
