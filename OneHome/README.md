# One Home

Prototype launcher for a Galaxy S23 Ultra. Install the APK, open **One Home**, then set it as the Home app.

Ready APK: [`releases/OneHome.apk`](../releases/OneHome.apk)

## Use

1. Install `releases/OneHome.apk`.
2. Open **One Home**.
3. Tap **Set as Home** and choose One Home. On the phone this is also under Settings → Apps → Choose default apps → Home app.
4. Home button and the swipe-up Home gesture then open One Home.

The home screen follows a Nothing OS layout: frosted widgets, circular icons, and a Search bar.

- First page: clock, battery, weather, and torch widgets.
- Swipe up for the apps list. Tap Search to find an app.
- Swipe down for the quick panel: Wi-Fi, Bluetooth, media, brightness, sound, torch, and settings.
- Long-press the widget page or an empty spot to edit. Drag icons. Drop one icon on another to make a folder. Drop on the bottom sheet to remove.
- Long-press an app for Open, App info, or Remove from Home.
- Tap a folder to open it. Long-press an app inside the folder to take it out.

The layout is saved on the phone. To go back to One UI Home, set the Home app back to **One UI Home**.

## Build

```bash
./gradlew assembleRelease
```

The sideload APK is `app/build/outputs/apk/release/app-release.apk`.
