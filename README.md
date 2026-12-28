# KindleDrop

**KindleDrop** is a lightweight Android app (Kotlin + Jetpack Compose + Material 3) that transfers ebooks directly from your Android phone to a jailbroken **Kindle running KOReader** over your phone's **Wi-Fi hotspot** or home Wi-Fi — no PC, USB cable, or cloud account required.

---

## What It's For

If you read on a jailbroken Kindle using **KOReader** (including setups with **Simple UI**) and keep your library in a folder like `books` (`/mnt/us/books`), sideloading normally means plugging the Kindle into a computer.

KindleDrop replaces that workflow with a simple **drop-and-send** flow right from your phone:

* Pick or share any ebook (`EPUB`, `PDF`, `MOBI`, `AZW3`, `CBZ`, `CBR`, `FB2`, `DJVU`, `TXT`, etc.).
* Automatically discover your Kindle on your Android hotspot or local Wi-Fi.
* Push one or more files directly into `/mnt/us/books` using KOReader's built-in SSH/SFTP server.

### Key Features

* **Drop Zone & Multi-file Picker:** Select one or multiple ebooks and upload them sequentially over a single SSH session.
* **Android Share Sheet Integration:** Share downloaded books straight from your browser, Telegram, Google Drive, or file manager into **KindleDrop** (with an optional **Auto-send shared books** setting).
* **Hotspot / LAN Auto-Discovery:** Tap **Find Kindle** to scan local IPv4 subnets (with `/proc/net/arp` hints) on port `2222` (configurable) and verify the `SSH-` banner so you don't have to type changing hotspot IPs.
* **Atomic Writes + SFTP Fallback:** Uploads via SFTP (`ChannelSftp`) to a temporary `.part` file first and renames on completion so KOReader won't index a half-written book. If Dropbear can't locate `sftp-server` (for example, some non-standard or KPM installs), it automatically falls back to direct SSH streaming (`mkdir -p && cat > ... && mv`).
* **Flexible Authentication:** Supports KOReader's passwordless mode, password auth, or an imported SSH private key (with optional passphrase).
* **Connection Tester & Transfer History:** **Test link** checks connectivity, reports the transfer method (`SFTP` or `SSH`), and shows free storage on the Kindle. Recent transfers are saved in a collapsible history list.
* **No Extra Kindle Plugins Required:** Works out of the box with KOReader's built-in `SSH` plugin.

---

## Download & Install

1. Open the [Releases page](https://github.com/apox889/KindleDrop/releases) and download the latest `KindleDrop-v*.apk` *(if the repo is private, sign into GitHub on your phone browser or the GitHub app first)*.
2. Open the APK on your Android phone (Android **8.0 / API 26+**).
3. Allow **"Install unknown apps"** for your browser or file manager if prompted, then tap **Install**.

---

## Kindle + KOReader Setup

> **Note:** Turning the plugin *on* in Plugin management is different from *starting* the SSH server.

### 1. Confirm the SSH plugin is enabled
* Open the KOReader top menu → **Wrench icon (Tools)** → **More tools** → **Plugin management**.
* Go to the page containing **SSH** and confirm the checkbox next to **SSH** is checked.

### 2. Configure and start the SSH server
* Tap the **Gear icon (⚙️)** next to the wrench → **Network** → **SSH server**.
* **Important:** If **`SSH server`** is already checked, the settings below it will be locked/grayed out. **Uncheck `SSH server` first** before changing options.
* Check **`Force close all connections on stop`** — this avoids a known KOReader bug where stopping SSH gets stuck.
* For quick transfers on your **private phone hotspot**, check **`Login without password (DANGEROUS)`** *(or leave it off and configure an SSH key — see Security Notes below)*.
* Leave **`Start SSH server with KOReader`** **unchecked** so SSH isn't left open all the time (safer and saves battery).
* Leave **`SSH port`** at the default **`2222`**.
* Check **`SSH server`** to start it. A popup will confirm it's running and show your Kindle's IP address.

### 3. Connect your Kindle to your phone's hotspot
* Turn on your Android **Wi-Fi hotspot**.
* Connect your Kindle's Wi-Fi to that hotspot and keep the Kindle **awake** while transferring (Kindle disconnects Wi-Fi when it sleeps).

---

## How to Use KindleDrop

### First-Time Connection
1. Open **KindleDrop** on your phone.
2. Tap **Find Kindle** to scan your hotspot/Wi-Fi for port `2222`.
   * If a single SSH device is found, it is selected automatically.
   * If multiple devices appear, tap your Kindle's IP chip.
   * Alternatively, tap **Edit** (or the gear icon) and enter the IP shown by KOReader manually.
3. Tap **Test link** to verify login, folder access (`/mnt/us/books`), transfer method (`SFTP` or `SSH`), and available storage.

### Sending Books (Two Ways)
* **In-app Drop Zone:** Tap **"Tap to drop ebooks"**, pick one or more files, review the queue, and tap **Send N to Kindle**.
* **From Any App (Share Sheet):** Download an EPUB/PDF in your browser or open it in a file manager → **Share** → **KindleDrop**.
  * If **Auto-send shared books** is enabled in Settings and a Kindle IP is already configured, uploading starts immediately.

### Day-to-Day Quick Workflow
1. Turn on phone hotspot & connect Kindle.
2. In KOReader: **Gear (⚙️) → Network → SSH server** → check **`SSH server`**.
3. Open **KindleDrop** (tap **Find Kindle** if the hotspot IP changed), drop/share your books, tap **Send**.
4. When finished, **uncheck `SSH server`** in KOReader.

*(If you're using KOReader's File Browser or Simple UI and don't see a new book immediately, reopen the `books` folder or refresh the directory.)*

---

## Settings Reference

| Setting | Default | Description |
| :--- | :--- | :--- |
| **Kindle IP address** | *(empty)* | Set automatically by **Find Kindle** or entered manually. |
| **SSH Port** | `2222` | Must match `SSH port` in KOReader (`2222` by default). |
| **Username** | `root` | KOReader Dropbear runs as `root` on Kindle. |
| **Books folder on Kindle** | `/mnt/us/books` | Kindle's USB root is `/mnt/us`, so `/mnt/us/books` maps to your `books` folder. Created automatically if missing. |
| **Authentication** | `No password` | `No password` matches KOReader's passwordless toggle; `Password` uses a root password; `SSH Key` imports a private key file (optional passphrase). |
| **SSH stream fallback** | `On` | Automatically falls back from SFTP to `mkdir -p && cat > ... && mv` if `sftp-server` is missing. |
| **Auto-send shared books** | `Off` | Starts uploading automatically when you share a file to KindleDrop. |

---

## Debugging & Troubleshooting

### KOReader & Kindle Issues

* **Can't find the SSH server toggle:**
  `Plugin management` only enables/disables loading the plugin. The actual server controls are under **Gear icon (⚙️) → Network → SSH server**.
* **SSH settings are grayed out:**
  Options like `Login without password` cannot be changed while `SSH server` is checked. **Uncheck `SSH server`** first, change the setting, then check it again.
* **Can't uncheck / stop `SSH server` (stuck shutting down):**
  This is a known bug in some KOReader versions (not caused by Simple UI) when stopping SSH with no active connections.
  1. Check **`Force close all connections on stop`** at the bottom of the SSH menu, then uncheck **`SSH server`**.
  2. If it's still stuck, **restart KOReader** — if `Start SSH server with KOReader` is unchecked, it will come back with SSH stopped.
* **SSH server fails to start on newer Kindles:**
  Some newer Kindle firmware builds are missing `libcrypt.so.1` required by older Dropbear binaries. Update KOReader to the latest release, or check `/mnt/us/koreader/crash.log` for the exact Dropbear error message.
* **Firewall blocking port `2222`:**
  Some Kindle firmware configurations filter incoming connections on port `2222`. If the server is running in KOReader and you still get timeouts from your phone, verify the Kindle IP first and check whether KOReader's SSH startup popup shows an error.
* **Books sent successfully, but missing in library:**
  * Double-check **Books folder on Kindle** is `/mnt/us/books` (and not a typo like `/books`).
  * Navigate out and back into your `books` folder in KOReader to refresh the listing.
  * If a transfer was interrupted mid-way, a `.part` file may remain in `/mnt/us/books` — retry sending the book to overwrite and rename it cleanly.

### Android App & Connection Errors

| Error / Symptom | Likely Cause | Fix |
| :--- | :--- | :--- |
| **`Find Kindle` finds nothing** | Kindle asleep, not on hotspot, VPN enabled, or client isolation | Wake the Kindle screen, verify both devices are on the same hotspot/Wi-Fi, disable any VPN on your phone, and confirm `SSH server` is checked in KOReader. |
| **Connection refused** | Dropbear isn't listening on port `2222` | Re-open **Gear → Network → SSH server** and check `SSH server`. Remember it stops when KOReader exits or the Kindle sleeps. |
| **Timed out / No route to host** | Kindle IP changed on hotspot reconnect, or Kindle went to sleep | Wake the Kindle and tap **Find Kindle** again to refresh the IP. |
| **SSH login failed / Auth fail** | Passwordless mode is off, wrong password, or invalid SSH key | Uncheck `SSH server`, check `Login without password (DANGEROUS)`, and re-check `SSH server` — or configure matching Password / SSH Key in KindleDrop Settings. |
| **SFTP failed** | `sftp-server` binary missing or non-standard KOReader path (e.g., some KPM installs) | Make sure **SSH stream fallback** is enabled in Settings so KindleDrop uses direct SSH streaming instead. |
| **Could not open file on phone** | Temporary share URI permission expired | Re-pick or re-share the file into KindleDrop and send again. |

### Command-Line Debugging Methods

If you want to isolate whether an issue is on your **Kindle**, **network/hotspot**, or the **Android app**, test from a computer on the same Wi-Fi/hotspot (or **Termux** on your Android phone):

1. **Find your Kindle's IP address**
   * Check the popup shown when starting SSH in KOReader, or on the Kindle home screen search bar type `;711` and press Enter to view Wi-Fi details.

2. **Check if port `2222` is reachable**
   ```bash
   nc -vz <KINDLE_IP> 2222
   ```
   A successful TCP check prints `succeeded` / `open`. You should also see an `SSH-2.0-dropbear...` banner if you connect with netcat:
   ```bash
   echo "" | nc -w 2 <KINDLE_IP> 2222
   ```

3. **Test SSH login with verbose output**
   ```bash
   ssh -vv -p 2222 root@<KINDLE_IP>
   ```
   Look for host key negotiation, authentication method errors, or immediate disconnects.

4. **Test SFTP subsystem separately**
   ```bash
   sftp -P 2222 root@<KINDLE_IP>
   ```
   If SSH works but SFTP fails with `subsystem request failed` or `sftp-server: not found`, keep **SSH stream fallback** enabled in KindleDrop.

5. **Inspect Kindle storage, folder, and Dropbear process (over SSH)**
   ```bash
   # Check target folder and any leftover .part files
   ls -la /mnt/us/books

   # Check available space on /mnt/us
   df -h /mnt/us

   # Confirm Dropbear is running and listening on port 2222
   ps | grep dropbear
   netstat -nlp | grep 2222

   # Check recent KOReader logs (helpful if SSH server fails to start)
   tail -n 50 /mnt/us/koreader/crash.log
   ```

6. **Test a manual file push via SSH stream (same fallback method KindleDrop uses)**
   ```bash
   cat test.epub | ssh -p 2222 root@<KINDLE_IP> "mkdir -p /mnt/us/books && cat > /mnt/us/books/test.epub"
   ```

7. **Check Android app logs over ADB (if debugging the app itself)**
   ```bash
   adb logcat -s AndroidRuntime:E System.err:W | grep -i kindledrop
   ```

---

## Project Structure

```text
KindleDrop/
├── .github/workflows/
│   └── android-release.yml          # CI: runs unit tests, builds debug APK, publishes Release
├── app/
│   ├── build.gradle.kts             # Android/Compose/JSch dependencies (minSdk 26, targetSdk 35)
│   ├── proguard-rules.pro           # Keep rules for JSch
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml  # Permissions & ACTION_SEND / SEND_MULTIPLE intent filters
│       │   ├── java/com/kindledrop/app/
│       │   │   ├── MainActivity.kt          # File picker, Share Sheet handling, Compose host
│       │   │   ├── data/KindleModels.kt     # Config, queue/history models, SharedPreferences store
│       │   │   ├── network/KindleScanner.kt # Hotspot/LAN /24 subnet SSH banner scanner
│       │   │   ├── network/KindleUploader.kt# JSch SFTP + atomic .part rename + SSH exec fallback
│       │   │   └── ui/
│       │   │       ├── MainScreen.kt        # Connection card, drop zone, queue, history
│       │   │       ├── SettingsSheet.kt     # Host, port, folder, auth & toggles sheet
│       │   │       ├── HelpDialog.kt        # In-app setup checklist
│       │   │       ├── MainViewModel.kt     # State management, batch transfers, scanning
│       │   │       └── theme/Theme.kt       # Parchment/ink Material 3 light & dark themes
│       │   └── res/                 # Adaptive icon, strings, themes
│       └── test/java/com/kindledrop/app/
│           └── PathUtilsTest.kt     # Unit tests for path sanitization, quoting, byte formatting
├── build.gradle.kts
├── gradle.properties
└── settings.gradle.kts
```

---

## Build From Source & CI

### Local Build Requirements
* JDK 17+
* Gradle 8.8
* Android SDK with `platforms;android-35` and `build-tools;35.0.0`

### Run Unit Tests & Build Debug APK
```bash
gradle :app:testDebugUnitTest :app:assembleDebug
```

Output APK:
```text
app/build/outputs/apk/debug/app-debug.apk
```

Verify APK signature and metadata:
```bash
apksigner verify --print-certs app/build/outputs/apk/debug/app-debug.apk
aapt2 dump badging app/build/outputs/apk/debug/app-debug.apk | head -n 10
```

### Automated GitHub Actions Release
The workflow in `.github/workflows/android-release.yml` automatically:
1. Installs Android SDK 35 components on `ubuntu-latest`.
2. Runs `gradle :app:testDebugUnitTest :app:assembleDebug`.
3. Uploads the APK as a workflow artifact and creates/updates the matching GitHub Release (`v1.0.0` on `main`, or the tag name when pushing `v*` tags).

*(Add `[skip ci]` to a commit message when updating documentation only to skip an unnecessary APK rebuild.)*

---

## Security Notes

* **Passwordless SSH (`Login without password (DANGEROUS)`):** Only enable this on your private phone hotspot or trusted home network, and uncheck **`SSH server`** in KOReader when you're done transferring books.
* **Host key verification:** KindleDrop sets `StrictHostKeyChecking = no` for convenience with ephemeral local hotspot IPs and self-generated Dropbear keys. It is designed strictly for personal local/hotspot transfers, not untrusted public Wi-Fi networks.
* **Credentials & keys:** Imported SSH private keys are copied into app-private storage (`filesDir/kindle_ssh_key`) and settings are stored locally in `SharedPreferences`.
* **SSH key auth:** For stricter security on shared networks, place your public key in KOReader's SSH public key directory, enable **`Login with key only`**, and import the matching private key in KindleDrop Settings.
