# Box Android Auto-Test MCP Server (`box-android-mcp`)

Lets Gemini install your latest Box APK, launch it, tap through the UI, capture live `adb logcat` crash/ANR/llama.cpp logs, and (optionally) update `.github/workflows/box-rust-ci.yml` + GitHub Release notes.

## Quick Start (Phone in Termux — No PC Needed)
```bash
git clone -b test/atomic-chat-ui https://github.com/kernel-tester-x/Box.git
cd Box/tools/box-android-mcp
chmod +x start-termux.sh
./start-termux.sh
```
1. Turn on **Settings → Developer options → Wireless debugging**, tap **Pair device with pairing code**, and run `adb pair 127.0.0.1:<port>` then `adb connect 127.0.0.1:<connect-port>` in a second Termux tab.
2. Copy the printed `https://<random>.trycloudflare.com/mcp` URL and **Bearer Token** into Gemini's Custom MCP Server settings.

## Quick Start (Windows Laptop — HP ProBook)
1. Install [Android Platform Tools (`adb`)](https://developer.android.com/tools/releases/platform-tools) and [cloudflared](https://developers.cloudflare.com/cloudflare-one/connections/connect-networks/downloads/).
2. Connect your Moto G45 via USB (with USB Debugging ON).
3. Double-click `start-laptop.bat` and paste the `https://<random>.trycloudflare.com/mcp` URL + Bearer Token into Gemini.

## Optional: Let `box-android-mcp` Also Edit GitHub Workflows & Release Notes
Set `GH_TOKEN` (a GitHub Personal Access Token with **`repo`** and **`workflow`** scopes) before running `start-termux.sh` or `start-laptop.bat`.
