# Photo Drop

Uploader for [`Photo Bank`](../PhotoBank/). Pick photos and videos and send them to the storage phone. They land in that phone’s `PhotoBank` folders.

## Use

1. On the storage phone, start **Photo Bank** and copy the PIN.
2. Install [`releases/PhotoDrop.apk`](../releases/PhotoDrop.apk) on the phone that has the photos.
3. Enter the PIN, choose photos and videos, tap **Upload**.

If the PIN lookup fails, paste the cloud link shown on the Photo Bank screen.

## Build

```bash
./gradlew assembleRelease
```
