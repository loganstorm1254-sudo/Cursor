# Ready-to-install APKs (Samsung / any Android 8+)

| File | What it is |
|------|------------|
| [`Seekara.apk`](Seekara.apk) | The **Seekara** app — browse [seekara.pt](https://www.seekara.pt/) (needs internet) |
| [`NotifyReceiver.apk`](NotifyReceiver.apk) | Notify: phone that should **get** notifications (Bluetooth only) |
| [`NotifySender.apk`](NotifySender.apk) | Notify: phone that should **send** notifications (Bluetooth only) |
| [`Walkie.apk`](Walkie.apk) | **Walkie-talkie** — install on any number of phones, works over internet on any network |
| [`PhotoBank.apk`](PhotoBank.apk) | **Photo Bank** — storage phone that keeps uploaded photos and videos |
| [`PhotoDrop.apk`](PhotoDrop.apk) | **Photo Drop** — upload photos and videos to the Photo Bank phone |
| [`NovaAI.apk`](NovaAI.apk) | **Nova AI** — your own AI trained from scratch + Wikipedia lookups, unlocks with your master API key |
| [`NovaAI-Windows.zip`](NovaAI-Windows.zip) | **Nova AI for Windows** — unzip, double-click `NovaAI.exe`, chat in your browser |
| [`Reel-Windows.zip`](Reel-Windows.zip) | **Reel** — Wi‑Fi movie stream from `D:\Movies` (MKV/MP4). Unzip, double-click `Reel.bat` |

## Install on Samsung

1. Download the APK → open in **My Files**.
2. Allow **Install unknown apps** if asked → **Install**.

## Use

### Notify apps

1. Bluetooth **ON** on both phones. Keep them close.
2. Receiver → **Start** (allow Bluetooth + notifications).
3. Sender → **Link receiver** once → send messages anytime after that.

### Photo Bank

1. `PhotoBank.apk` 1.0.3 on the storage phone → note the PIN → **Start bank**. Leave it running. The Photos screen shows the stored library.
2. Open the web dash → same PIN → choose photos and videos → **Upload**. Paste the cloud link from the phone if the PIN does not find the bank.
3. On the bank phone, the grid shows stored files. **Delete** removes one.
4. Files are kept in `Pictures/PhotoBank` and `Movies/PhotoBank`. `PhotoDrop.apk` can still upload from another phone.

### Walkie (walkie-talkie)

1. `Walkie.apk` on every phone — 2 or 20, doesn't matter. Phones can be **anywhere** — mobile data or different Wi-Fi, they just need internet.
2. All phones: type the **same PIN** (4+ digits) → **Connect** → allow microphone.
3. The screen counts the other devices on the channel → **hold the big button** to talk.

### Nova AI (your own AI)

1. Install `NovaAI.apk` — the AI lives inside the app; internet is only used when it checks Wikipedia.
2. Open it and paste the **master API key** from [`NovaAI/MASTER_KEY.txt`](../NovaAI/MASTER_KEY.txt) → **Unlock Nova**.
3. Chat! Try `tell me a joke`, `what is 7 plus 5`, `name 3 colors`, `what is a black hole?`.

### Nova AI for Windows

1. Download [`NovaAI-Windows.zip`](NovaAI-Windows.zip) and unzip it (keep the folder together).
2. Double-click **`NovaAI.exe`**.
3. Your browser opens the chat page. Unlock with `sk-nova-m00ny4xe` (or the long key in `MASTER_KEY.txt`).
4. First run downloads the model (~11 MB); after that it works offline. Leave the console window open while you chat.

### Reel (Wi‑Fi movies from D:\Movies)

1. Download [`Reel-Windows.zip`](Reel-Windows.zip), unzip, overwrite old files.
2. Put `.mkv` / `.mp4` in `D:\Movies`.
3. Run **`Reel.bat`** → **Yes** to Administrator.
4. On PC: scan the **QR** with your phone, or open PHONE-URL.txt (`http://YOUR-IP:8787/`).
5. Tap a movie → **Open in VLC** (best audio) or **Play here**.