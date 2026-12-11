# TeleBackup

Phone → Telegram backup app (native Android, Java, no Gradle).

## What it backs up

- Photos, videos, music/recordings (MediaStore)
- WhatsApp media + `msgstore*.crypt` databases
- Download / Documents / Movies / Music / Recordings
- Whole internal storage (optional, skips `Android/data`, `Android/obb`)
- Contacts (vCard + CSV), call log (CSV), SMS (JSONL), account names (CSV)
- `device-info.txt` report

Files are sent with `sendDocument` (original quality) to the chat of a Telegram bot.

## Setup (in the app)

1. Telegram e `@BotFather` → `/newbot` → token copy.
2. App e token paste → **Connect** → **Open bot** → `/start` pathan → **Detect chat**.
3. **Grant all-files access** (WhatsApp / whole storage er jonno).
4. Sources select kore **Start backup**.

## Auto update

On open (throttled to once per 3 h) the app calls
`https://api.github.com/repos/mahdi2372/TeleBackup/releases/latest`, compares the tag with its
own version, and offers **Download & install**. The downloaded APK is checked against the
installed app's signing certificate before the installer is opened, so a tampered APK is rejected.

Stock Android always shows the system install prompt — silent self-update needs root/device-owner.
Note: in Android settings the app needs *Install unknown apps* allowed once.

Release flow: `gh release create vX.Y TeleBackup.apk` — the app picks up the newest non-prerelease
release automatically.

## Limits and big files

- Telegram Bot API: max **50 MB per upload**. Files bigger than 45 MB are sent as
  `name.part01of07`, `name.part02of07`, … (45 MB each) — nothing is skipped.
- Merge parts later (all in one folder):

  ```bash
  cat "video.mp4.part"* > video.mp4        # Linux / Mac / Termux
  copy /b video.mp4.part01of07+video.mp4.part02of07 video.mp4   # Windows
  ```

- `split-files.txt` (uploaded at the end) lists every split file with its part count.
- Bot rate limit ~1 upload/second per chat, so 10k files ≈ 3 hours.
- Resume: every uploaded file/part is recorded in `ledger.jsonl`; re-runs skip them.
  **Reset history** clears it.

## Build

```bash
bash build.sh        # needs ~/.android-sdk (build-tools 34, platform 34), JDK 17
```

Output: `TeleBackup.apk` (debug-keystore signed, `~/.android/telebackup.jks`, pass `android`).
Manual toolchain: `aapt2` (system) → `javac` → `d8` → `tools/align.py` → `apksigner`.

## Not possible (and why)

Email/account **passwords** cannot be read or backed up by any normal Android app — the OS
sandbox does not expose them, and exporting credentials would be a security risk. Use Google
Takeout for mail data and a password manager for credentials. The app exports the *list* of
accounts (name/type) for reference.
