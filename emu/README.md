# emu

Android player for **early iPhone and iPod touch IPAs**. The icon is an apple, the app is named **emu**, and it keeps a folder at:

`Android/data/app.emu/files/ipas`

Drop `.ipa` files in that folder (or use **Import IPA**). They show up on the shelf. Tap one to play it. A long press removes it. **Emu Bird** is already in the folder so there is something to launch the first time.

## What actually runs

emu is a 32-bit early-iOS runtime:

- Thumb-2 interpreter
- Objective-C message dispatch
- a small UIKit (windows, views, images, labels, colors, timers, display links, touches)

Emu Bird is a real armv7 IPA. Its gravity, pipes, and tap-to-flap are guest code calling that UIKit. It is an original sample, not somebody else's game.

An App Store IPA is FairPlay-encrypted. emu does not decrypt those. The iPod screen says so, instead of sitting there black. Flappy Bird 1.0 is one of those store IPAs, and the game itself draws with OpenGL (cocos2d). A decrypted copy can show simple sprite batches. If nothing is drawn, the screen says why. Emu Bird is the title that plays immediately.

Best results: an **unencrypted 32-bit** IPA that draws with UIKit, the kind of build early iPhone OS and iPod touch apps used.

## Install

`releases/emu.apk` on Android 8 or newer. Allow install from your files app if Android asks.

The folder is app-private. On Android 11 and newer a normal file manager often cannot write into `Android/data`, so use **Import IPA**, or:

```bash
adb push game.ipa /sdcard/Android/data/app.emu/files/ipas/
```
