# Photo Bank

The storage phone. Start the bank, leave it running, and incoming photos and videos are saved in the phone’s own folders:

- Photos: `Pictures/PhotoBank`
- Videos: `Movies/PhotoBank`

The other phone uploads with [`Photo Drop`](../PhotoDrop/).

## Use

1. Install [`releases/PhotoBank.apk`](../releases/PhotoBank.apk) on the phone that should keep the files.
2. Open **Photo Bank**. Note the PIN.
3. Tap **Start bank** and leave the notification running.
4. On the other phone, open **Photo Drop**, enter the same PIN, choose photos or videos, and upload.

The cloud link works while Photo Bank is started and the phone has internet. Stopping the bank closes the link. The link is a temporary public tunnel to this phone. Anyone who has both the link and the PIN can upload, so keep the PIN private. Install version 1.0.1 or newer of both apps. An interrupted upload is discarded, so a half-written file is not left in the PhotoBank folder.

## Build

```bash
./gradlew assembleRelease
```
