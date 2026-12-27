# KindleDrop

A lightweight Android app (Kotlin + Jetpack Compose) that pushes ebooks (`EPUB`, `PDF`, `MOBI`, `AZW3`, `CBZ`, `FB2`, `DJVU`, `TXT`, etc.) directly to a jailbroken Kindle running **KOReader** over your phone's Wi-Fi hotspot or local Wi-Fi — no PC or USB cable required.

## Features

- **Drop Zone & Multi-file Picker:** Pick one or multiple ebooks and push them over a single SSH session.
- **Android Share Sheet Support:** Share any downloaded book straight from your browser, Telegram, Drive, or file manager to **KindleDrop**.
- **Hotspot Subnet Scanner:** Tap **Find Kindle** to auto-discover your Kindle's SSH server (`port 2222` by default) on your Android hotspot or Wi-Fi network.
- **SFTP + Automatic SSH Stream Fallback:** Uses SFTP (`ChannelSftp`) first and writes atomically via a `.part` temp file before renaming. If your Kindle's Dropbear build can't locate `sftp-server` (for example, some KPM installs), it seamlessly falls back to `mkdir -p && cat > ... && mv`.
- **Auth Modes:** Supports KOReader's passwordless mode, password login, or imported SSH private key.
- **Transfer History:** Keeps a recent log of sent/failed books.

## Kindle + KOReader Setup

1. Turn on your Android phone's **Wi-Fi hotspot** and connect your Kindle to it.
2. Open **KOReader** on your Kindle.
3. Enable the built-in SSH server:
   - Top menu → **Tools (wrench)** → **More tools** → **SSH server** (or **Network** → **SSH server** on newer KOReader builds).
4. For quick hotspot use, enable **"Login without password (danger)"** (only use this on your private hotspot — disable SSH when finished).
   - Default port: `2222`
   - Default username: `root`
   - Default target folder: `/mnt/us/books` (the `books` folder at your Kindle's USB root)
5. Open **KindleDrop**, tap **Find Kindle**, wake your Kindle screen while transferring, and tap **Send to Kindle**.

### Troubleshooting

- **Connection refused:** Make sure KOReader's SSH server is actively running (it stops when KOReader exits or the Kindle sleeps).
- **Timed out:** Wake your Kindle so Wi-Fi reconnects, then tap **Find Kindle** again — Android hotspots can assign a new IP on each reconnect.
- **Newer Kindle SSH won't start:** Some newer Kindle firmwares lack `libcrypt.so.1` for older Dropbear builds; updating KOReader or checking KOReader's SSH error message fixes it.

## Build From Source

```bash
gradle :app:testDebugUnitTest :app:assembleDebug
```

The debug APK is generated at:
`app/build/outputs/apk/debug/app-debug.apk`
