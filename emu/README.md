# emu

Android player for **early iPhone and iPod touch IPAs**. The icon is an apple, the app is named **emu**, and it keeps a folder at:

`Android/data/app.emu/files/ipas`

Drop `.ipa` files in that folder (or use **Import IPA**). They show up on the shelf. Tap one to play it. A long press removes it. **Emu Bird** is already in the folder so there is something to launch the first time.

## What actually runs

Picked games boot in touchHLE 0.3.0 (arm64). Tap the title on the emu shelf, then tap it again on the touchHLE screen. That screen exists because the Android build of touchHLE has no command line.

touchHLE is the iPhone OS 2.x / 3.x and iOS 4.0.x high-level emulator: `UIApplicationMain`, UIKit, OpenGL ES, and OpenAL. A missing startup symbol, `dlsym`, or Objective-C method returns through that runtime (zero or nil) and is logged, instead of aborting the boot.

Emu Bird is a real armv7 IPA that ships in the folder. It is an original sample, not somebody else's game.

An App Store IPA is FairPlay-encrypted. emu does not decrypt those. The message says so before touchHLE starts. Best results: a **decrypted** early iPhone or iPod touch IPA.

## Install

`releases/emu.apk` on Android 8 or newer. Allow install from your files app if Android asks.

The folder is app-private. On Android 11 and newer a normal file manager often cannot write into `Android/data`, so use **Import IPA**, or:

```bash
adb push game.ipa /sdcard/Android/data/app.emu/files/ipas/
```
