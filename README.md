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

## Limits

- Telegram Bot API: max **50 MB per file** (bigger files are skipped and listed in `skipped-oversize.txt`).
- Bot rate limit ~1 file/second per chat, so 10k files ≈ 3 hours.
- Resume: every uploaded file is recorded in `ledger.jsonl`; re-runs skip them. **Reset history** clears it.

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
