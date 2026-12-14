# One Home

Prototype launcher for a Galaxy S23 Ultra. Install the APK, open **One Home**, then set it as the Home app.

Ready APK: [`releases/OneHome.apk`](../releases/OneHome.apk)

## Use

1. Install `releases/OneHome.apk`.
2. Open **One Home**.
3. Tap **Set as Home** and choose One Home. On the phone this is also under Settings → Apps → Choose default apps → Home app.
4. Home button and the swipe-up Home gesture then open One Home.

On the home screen:

- Swipe up for the apps list. Search, tap to open, long-press to add an app to Home.
- Swipe down for Finder.
- Long-press the clock or an empty spot to edit. Drag icons. Drop one icon on another to make a folder. Drop on the bottom sheet to remove.
- Long-press an app for Open, App info, or Remove from Home.
- Tap a folder to open it. Long-press an app inside the folder to take it out.

The layout is saved on the phone. To go back to One UI Home, set the Home app back to **One UI Home**.

## Build

```bash
./gradlew assembleRelease
```

The sideload APK is `app/build/outputs/apk/release/app-release.apk`.
