# VSCode4Googlebook

A native, desktop-class **Visual Studio Code** Android application built for **Googlebook** (and Android desktop-mode devices), powered by **OpenVSCode Server** or **Official VS Code (`code serve-web`)** running inside the Android Terminal Linux VM—or on any remote Linux server over SSH.

---

## Architecture

Electron does not run natively on Android. **VSCode4Googlebook** mirrors VS Code's own client–server architecture: a lightweight, chrome-free native Android desktop shell (**Kotlin + Jetpack Compose + Chromium WebView**) connects to a real VS Code server running inside your on-device **Android Terminal Linux VM** (or a remote Linux host over an encrypted SSH tunnel).

```mermaid
flowchart LR
    subgraph Host["Android Host (Googlebook Desktop App)"]
        LP["Minimal Launchpad & Recent Folders"]
        Sheet["Slide-Over Settings (Auto-Save)"]
        SSH["Built-in JSch SSH Tunnel & Control"]
        Keys["Hardware Keyboard Shortcut Bridge"]
        WV["Chrome-Free Native VS Code Windows"]
        LP --> WV
        Keys --> WV
        LP --> SSH
    end

    subgraph LocalVM["Android Terminal Linux VM (Debian)"]
        LocalSSH["User-Scoped SSH Control (Port 2222)"]
        LocalSrv["OpenVSCode Server / code serve-web (Port 3000)"]
        LocalSSH --> LocalSrv
    end

    subgraph Remote["Remote Linux Server / Cloud VM"]
        RemoteSrv["OpenVSCode Server / code serve-web"]
    end

    WV <-->|"Loopback Port Forwarding"| LocalSrv
    SSH <-->|"Auto-Start & Restart"| LocalSSH
    SSH <-->|"Encrypted SSH Port Forward"| RemoteSrv
    WV <-->|"Forwarded Local Port"| SSH
```

---

## Features

- **Ultra-Minimal Desktop Launchpad (Material 3 Adaptive):**
  - Clean split-pane interface with a **Workspaces** sidebar, **Recent Folders** 1-click launch cards, and a **Blank Workspace** quick-start card.
  - Interactive **Live Status Pill** (tap to re-ping server health and latency) and consolidated **`⋮` actions menu** (`First-Time VM Setup`, `Restart Server (SSH)`, `Open Blank Window`).
  - **Slide-Over Settings Sheet** with **debounced auto-save** and a collapsible **Advanced & Security** section.
- **Dual Connectivity (Local VM + Remote SSH):**
  - Connects directly to your local **Android Terminal Linux VM** (`127.0.0.1:3000`) with automatic SSH start/restart (`127.0.0.1:2222`).
  - Built-in **JSch SSH port-forwarding client** to connect to any remote Linux dev server or cloud VM using SSH keys or password.
- **Dual VS Code Backend Support:**
  - **OpenVSCode Server** *(default)* — open-source upstream-aligned VS Code server with Open VSX extensions and custom `VSCode for Googlebook` Welcome branding.
  - **Official `code serve-web`** — Microsoft's official VS Code CLI server (unlocks the official VS Code Marketplace, GitHub Copilot, and Settings Sync).
- **Native Multi-Window Desktop Experience:**
  - Clicking **Launch IDE** lets you choose a folder or open a **Blank Workspace** in a **dedicated, chrome-free Android window** (`WorkspaceWindowActivity`).
  - VS Code's internal **File → New Window** and **Open Folder in New Window** popups are intercepted and opened in new authenticated native Android windows instead of external browser tabs.
  - External `https://` OAuth sign-in popups (GitHub / Microsoft) route cleanly to Android's browser.
- **Desktop Keyboard & Input Support:**
  - Hardware keyboard bridge for `Ctrl+P`, `Ctrl+Shift+P`, `Ctrl+W`, `F1–F12`, and remappable `Alt+Space → Ctrl+Space` (IntelliSense).
  - Right-click context menus, SAF file upload picker, `DownloadManager` downloads, and Android desktop shortcut overlay (`onProvideKeyboardShortcuts`).
- **Security by Default:**
  - Mandatory auth tokens and SSH private keys encrypted at rest using **AES-256-GCM in Android Keystore**.
  - `network_security_config.xml` restricts cleartext HTTP strictly to `127.0.0.1` and `localhost` (HTTPS everywhere else).
  - Minimal Android permissions (`INTERNET`, `ACCESS_NETWORK_STATE`).

---

## Quick Start (Googlebook)

### Prerequisites
- A **Googlebook** (or Android 15/16+ device with the built-in **Android Terminal** Linux VM enabled).
- The `VSCode4Googlebook` APK installed (from GitHub Releases or built from source below).

### First-Time Setup (One-Time Only)
1. Open **VSCode4Googlebook** and select **Local Linux VM**.
2. *(Optional)* Tap the **⚙ Settings** icon to pick your preferred engine (**OpenVSCode** or **Official `code serve-web`**).
3. Tap **`⋮` → First-Time VM Setup** (or simply click **Launch IDE** on a fresh install).
   - The app automatically generates a secure auth token and SSH keypair, and builds your one-line setup command.
4. Tap **Open Terminal** — this copies the setup command to your clipboard and opens the **Android Terminal** app.
5. Paste the command (`Ctrl+Shift+V` or right-click → Paste) and press **Enter**.
   - Wait ~30 seconds until Terminal prints **`VSCode4Googlebook VM Setup Complete!`**.
6. **Enable Port Forwarding in Android Terminal:**
   - Open **Android Terminal → Settings → Port forwarding**.
   - Toggle **ON** port **`3000`** (`node` — VS Code Server) and port **`2222`** (`sshd` — local SSH auto-start).
   - *Why manual?* Android's Virtualization Framework (AVF) isolates VM networking from the Android host, so port forwarding cannot be enabled from inside a Linux shell script.
7. Return to **VSCode4Googlebook** and tap **Verify & Connect** (or **Launch IDE**).

### Adding a Remote SSH Server
1. Click **`+`** in the **Workspaces** sidebar.
2. Select **Remote SSH Server** and enter your workspace name, server host/IP, SSH port (default `22`), SSH username, and remote IDE port (default `3000`).
3. On your remote Linux host, run the same idempotent bootstrap script with `--no-ssh`:
   ```bash
   bash scripts/setup-openvscode.sh --port 3000 --token "<YOUR_TOKEN>" --no-ssh
   ```
4. Open **⚙ Settings → Advanced & Security** in the app to paste your connection token and choose SSH key or password authentication.

---

## Desktop Keyboard Shortcuts

| Shortcut | Action |
| :--- | :--- |
| `Ctrl+P` | VS Code Quick Open |
| `Ctrl+Shift+P` | VS Code Command Palette |
| `Ctrl+W` | Close active VS Code editor tab |
| `Alt+Space` | Remapped to `Ctrl+Space` (IntelliSense) when Android intercepts `Ctrl+Space` |
| `F1` – `F12` | Forwarded directly to VS Code (`F11` toggles fullscreen) |
| `Ctrl+Shift+O` | Quick Workspace Switcher |
| `Ctrl+=` / `Ctrl+-` | Zoom IDE in / out (`75%`–`175%`) |

*(All remappings can be toggled via the **Keys** icon in the left navigation rail.)*

---

## Troubleshooting

### 1. "Verify & Connect" times out or says "VM asleep / Unreachable"
- **Check Port Forwarding:** Open **Android Terminal → Settings → Port forwarding** and confirm **`node (3000)`** is listed under *Listening ports* and toggled **ON**.
- **Check Server Status inside Terminal:**
  ```bash
  ~/.local/bin/vscode4gb-ctl status
  ~/.local/bin/vscode4gb-ctl logs
  ```
- **Restart the Server:** Run `~/.local/bin/vscode4gb-ctl restart` in Terminal (or use **`⋮` → Restart Server (SSH)** in the app once port `2222` is forwarded).

### 2. Browser opens with "Forbidden" when clicking New Window
- Make sure you are running **v1.0.4 or newer**. Older versions routed local `127.0.0.1` popups to the external browser without the WebView's auth cookie. Newer versions intercept local popups via `LocalPopupRouter` and open a new authenticated native `WorkspaceWindowActivity`.

### 3. Linux VM went to sleep after closing the lid
- Keep **Auto-wake VM** enabled (under **⚙ Settings → Advanced & Security**). When the VM is asleep, tapping **Launch IDE** opens Terminal to wake the VM and polls until port `3000` responds.

### 4. GitHub / Microsoft Sign-In Popup (in `code serve-web` mode)
- External `https://` auth URLs automatically open in Android's browser so OAuth device-code and sign-in flows complete cleanly, then return to VSCode4Googlebook.

### 5. `sshd` not installed in the Linux VM
- `scripts/setup-openvscode.sh` attempts to install `openssh-server` via `sudo apt-get` if missing. If your VM doesn't have `sudo`, run with `--no-ssh` and manage the server directly with `~/.local/bin/vscode4gb-ctl start`.

---

## Building from Source

### Requirements
- **JDK 21** (`openjdk-21-jdk-headless`)
- **Android SDK 35** (`platforms/android-35`, `build-tools/35.0.0`, `platform-tools`)
- Create `local.properties` in the project root pointing to your Android SDK:
  ```properties
  sdk.dir=/path/to/Android/Sdk
  ```

### Commands
```bash
# Run all JVM unit & Robolectric Compose UI tests
./gradlew :app:testDebugUnitTest

# Run Android Lint
./gradlew :app:lintDebug

# Build debug APK (outputs app/build/outputs/apk/debug/VSCode4Googlebook-debug.apk)
./gradlew :app:assembleDebug
```

> **Note for Android Laptop / low-RAM Linux VMs:** Add `--no-watch-fs --project-cache-dir="$HOME/.cache/projects/VSCode4Googlebook/gradle"` and `export MALLOC_ARENA_MAX=2` to avoid FUSE I/O overhead.

---

## Roadmap & Future Improvements

- [ ] **Phase 4 — Mobile & Pixel Phone Ergonomics:** Compact single-pane layouts and a collapsible touch shortcut bar (`Esc`, `Tab`, `Ctrl`, `Alt`, arrow keys, Command Palette) when no hardware keyboard is attached.
- [ ] **Live SSH Folder Browser:** Interactive directory tree with clickable breadcrumbs inside the Launch Workspace picker (powered by the local/remote SSH channel).
- [ ] **SSH Host-Key Verification (`known_hosts`):** Prompt and pin SSH server fingerprints for remote connections.
- [ ] **Release Build Hardening:** Enable R8 minification (`isMinifyEnabled = true`), resource shrinking (`isShrinkResources = true`), and signed GitHub Release APKs.
- [ ] **JaCoCo Code Coverage & CI:** Automated GitHub Actions workflow running unit tests, Robolectric UI tests, Lint, and APK builds on every PR.

---

## License

MIT License — see [LICENSE](./LICENSE).
