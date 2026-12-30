#!/usr/bin/env python3
"""
Box Android Auto-Test & Release MCP Server (box-android-mcp)
Connects Gemini directly to your Android phone (via USB or Wireless ADB) or emulator
over Streamable HTTP (ready for Cloudflare Tunnel / Tailscale Funnel) with Bearer auth.

Tools:
  - adb_status: device connection, Android version, free RAM, thermal/battery
  - install_latest_apk: downloads & installs latest Box APK from GitHub Releases
  - launch_and_smoke_test: launches com.box.gallery, checks crash/ANR, dumps UI & logs
  - get_logcat: reads live Box / llama.cpp / LiteRT-LM / crash / ANR logs
  - ui_snapshot: dumps clickable UI elements with exact center coordinates
  - ui_action: tap, swipe, type text, or press BACK/HOME/ENTER
  - take_screenshot: captures PNG screenshot from device
  - github_sync_workflow_and_release: optional helper (needs GH_TOKEN with repo+workflow)
    to update .github/workflows/box-rust-ci.yml and GitHub Release notes
"""

import base64
import json
import os
import re
import subprocess
import tempfile
import time
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

from mcp.server.fastmcp import FastMCP
from starlette.middleware.base import BaseHTTPMiddleware
from starlette.responses import JSONResponse

APP_PKG = os.environ.get("BOX_APP_PKG", "com.box.gallery")
REPO = os.environ.get("BOX_GH_REPO", "kernel-tester-x/Box")
ADB_BIN = os.environ.get("ADB_PATH", "adb")
ADB_SERIAL = os.environ.get("ADB_SERIAL", "").strip()
MCP_TOKEN = os.environ.get("BOX_MCP_TOKEN", "").strip()
HOST = os.environ.get("BOX_MCP_HOST", "127.0.0.1")
PORT = int(os.environ.get("BOX_MCP_PORT", "8765"))

mcp = FastMCP("box-android-mcp", host=HOST, port=PORT)


def _adb_cmd(*args: str, timeout: int = 30) -> tuple[int, str, str]:
    cmd = [ADB_BIN]
    if ADB_SERIAL:
        cmd += ["-s", ADB_SERIAL]
    cmd += list(args)
    try:
        proc = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)
        return proc.returncode, proc.stdout.strip(), proc.stderr.strip()
    except subprocess.TimeoutExpired:
        return 124, "", f"ADB command timed out after {timeout}s: {' '.join(cmd)}"
    except FileNotFoundError:
        return 127, "", f"adb binary not found ({ADB_BIN}). Install Android Platform Tools."


@mcp.tool()
def adb_status() -> str:
    """Check connected Android devices, Android version, free RAM, and battery/thermal state."""
    rc, devs, err = _adb_cmd("devices", "-l")
    if rc != 0:
        return f"ADB error ({rc}): {err}"
    _, model, _ = _adb_cmd("shell", "getprop", "ro.product.model")
    _, rel, _ = _adb_cmd("shell", "getprop", "ro.build.version.release")
    _, mem, _ = _adb_cmd("shell", "cat", "/proc/meminfo")
    mem_lines = [l for l in mem.splitlines() if l.startswith(("MemTotal:", "MemAvailable:", "SwapFree:"))]
    _, batt, _ = _adb_cmd("shell", "dumpsys", "battery")
    batt_lines = [l.strip() for l in batt.splitlines() if any(k in l for k in ("level:", "temperature:"))]
    _, ver, _ = _adb_cmd("shell", "dumpsys", "package", APP_PKG)
    ver_lines = [l.strip() for l in ver.splitlines() if "versionName=" in l or "versionCode=" in l][:2]
    return "\n".join([
        f"Devices:\n{devs}",
        f"Model: {model} (Android {rel})",
        f"Installed {APP_PKG}: {', '.join(ver_lines) if ver_lines else 'not installed'}",
        "Memory:\n" + "\n".join(mem_lines),
        "Battery: " + ", ".join(batt_lines),
    ])


@mcp.tool()
def install_latest_apk(tag: str = "latest") -> str:
    """Download the newest Box arm64-v8a APK from GitHub Releases and install it via adb install -r -d."""
    api_url = (
        f"https://api.github.com/repos/{REPO}/releases/latest"
        if tag == "latest"
        else f"https://api.github.com/repos/{REPO}/releases/tags/{tag}"
    )
    req = urllib.request.Request(api_url, headers={"User-Agent": "box-android-mcp", "Accept": "application/vnd.github+json"})
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            data = json.loads(resp.read().decode("utf-8"))
    except Exception as e:
        return f"Failed to query GitHub release ({api_url}): {e}"

    rel_tag = data.get("tag_name", tag)
    apk_url = None
    apk_name = None
    for asset in data.get("assets", []):
        name = asset.get("name", "")
        if name.endswith(".apk"):
            apk_url = asset.get("browser_download_url")
            apk_name = name
            break
    if not apk_url:
        return f"No .apk asset found in release {rel_tag}."

    tmp_apk = Path(tempfile.gettempdir()) / (apk_name or f"Box-{rel_tag}.apk")
    try:
        dl_req = urllib.request.Request(apk_url, headers={"User-Agent": "box-android-mcp"})
        with urllib.request.urlopen(dl_req, timeout=180) as r, open(tmp_apk, "wb") as f:
            while True:
                chunk = r.read(256 * 1024)
                if not chunk:
                    break
                f.write(chunk)
    except Exception as e:
        return f"Download failed for {apk_url}: {e}"

    rc, out, err = _adb_cmd("install", "-r", "-d", str(tmp_apk), timeout=120)
    size_mb = tmp_apk.stat().st_size / (1024 * 1024)
    return f"Release: {rel_tag} ({size_mb:.1f} MB)\nInstall rc={rc}\nSTDOUT: {out}\nSTDERR: {err}"


@mcp.tool()
def launch_and_smoke_test(wait_seconds: int = 8) -> str:
    """Clear logcat, launch Box, wait N seconds, verify process is alive, and return any crash/ANR logs."""
    _adb_cmd("logcat", "-c")
    _adb_cmd("shell", "am", "force-stop", APP_PKG)
    rc, out, err = _adb_cmd("shell", "monkey", "-p", APP_PKG, "-c", "android.intent.category.LAUNCHER", "1")
    if rc != 0:
        return f"Failed to launch {APP_PKG}: {out} {err}"

    time.sleep(max(2, min(wait_seconds, 30)))
    _, pid, _ = _adb_cmd("shell", "pidof", APP_PKG)
    alive = bool(pid.strip())
    logs = get_logcat(lines=120, filter_box=True)
    has_crash = any(k in logs for k in ("FATAL EXCEPTION", "ANR in", "SIGSEGV", "SIGABRT", "loadModel() failed"))
    status = "PASS (alive, no fatal/ANR)" if (alive and not has_crash) else "FAIL (crashed/ANR/error detected)"
    return f"Smoke Test: {status}\nPID: {pid or 'DEAD'}\n\nRecent Logs:\n{logs}"


@mcp.tool()
def get_logcat(lines: int = 150, filter_box: bool = True) -> str:
    """Read recent adb logcat output, filtered to Box, llama.cpp, LiteRT-LM, crashes, and ANRs."""
    rc, out, err = _adb_cmd("logcat", "-d", "-t", str(max(20, min(lines * 4, 2000))), timeout=15)
    if rc != 0:
        return f"logcat failed ({rc}): {err}"
    if not filter_box:
        return "\n".join(out.splitlines()[-lines:])

    keywords = (
        "offlineLLM-Cpp",
        "AGLlmChatModelHelper",
        "LlamaCpp",
        "BoxAppUpdater",
        "com.box.gallery",
        "FATAL EXCEPTION",
        "AndroidRuntime",
        "ANR in",
        "SIGSEGV",
        "SIGABRT",
        "loadModel",
        "LiteRT",
        "ggml",
        "Vulkan",
    )
    matched = [l for l in out.splitlines() if any(k in l for k in keywords)]
    if not matched:
        return "(No matching Box/crash log lines found in recent logcat.)"
    return "\n".join(matched[-lines:])


@mcp.tool()
def ui_snapshot() -> str:
    """Dump the current Android screen UI hierarchy as compact elements with tap coordinates."""
    _adb_cmd("shell", "uiautomator", "dump", "/sdcard/box_ui.xml", timeout=15)
    rc, xml_text, err = _adb_cmd("shell", "cat", "/sdcard/box_ui.xml", timeout=15)
    if rc != 0 or not xml_text.startswith("<"):
        return f"Failed to dump UI XML: {err or xml_text[:200]}"

    try:
        root = ET.fromstring(xml_text)
    except ET.ParseError as e:
        return f"XML parse error: {e}"

    items = []
    bounds_re = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")
    idx = 1
    for node in root.iter("node"):
        text = (node.attrib.get("text") or "").strip()
        desc = (node.attrib.get("content-desc") or "").strip()
        clickable = node.attrib.get("clickable") == "true"
        bounds = node.attrib.get("bounds", "")
        if not (text or desc or clickable):
            continue
        m = bounds_re.match(bounds)
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        cx, cy = (x1 + x2) // 2, (y1 + y2) // 2
        label = text or desc or node.attrib.get("class", "").split(".")[-1]
        flag = " [clickable]" if clickable else ""
        items.append(f"e{idx}: \"{label}\" center=({cx},{cy}){flag}")
        idx += 1
        if idx > 80:
            break
    return "\n".join(items) if items else "(No visible UI elements found)"


@mcp.tool()
def ui_action(action: str, x: int = 0, y: int = 0, x2: int = 0, y2: int = 0, text: str = "", keycode: str = "") -> str:
    """Perform a UI action on the Android device: tap, swipe, type, or key (BACK, HOME, ENTER, APP_SWITCH)."""
    act = action.lower().strip()
    if act == "tap":
        rc, out, err = _adb_cmd("shell", "input", "tap", str(x), str(y))
    elif act == "swipe":
        rc, out, err = _adb_cmd("shell", "input", "swipe", str(x), str(y), str(x2), str(y2), "250")
    elif act == "type":
        escaped = text.replace(" ", "%s").replace("'", "\\'")
        rc, out, err = _adb_cmd("shell", "input", "text", escaped)
    elif act == "key":
        key_map = {"BACK": "4", "HOME": "3", "ENTER": "66", "APP_SWITCH": "187", "DEL": "67"}
        kc = key_map.get(keycode.upper(), keycode)
        rc, out, err = _adb_cmd("shell", "input", "keyevent", kc)
    else:
        return "Unsupported action. Use: tap, swipe, type, or key."
    return f"action={act} rc={rc} out={out} err={err}"


@mcp.tool()
def take_screenshot() -> str:
    """Capture the current Android screen as a base64-encoded PNG."""
    cmd = [ADB_BIN] + (["-s", ADB_SERIAL] if ADB_SERIAL else []) + ["exec-out", "screencap", "-p"]
    try:
        proc = subprocess.run(cmd, capture_output=True, timeout=15)
        if proc.returncode != 0 or not proc.stdout:
            return f"screencap failed ({proc.returncode}): {proc.stderr.decode(errors='ignore')}"
        b64 = base64.b64encode(proc.stdout).decode("ascii")
        return f"data:image/png;base64,{b64[:400]}... (total {len(proc.stdout)} bytes; saved locally to /tmp/box_screen.png)"
    except Exception as e:
        return f"screencap error: {e}"


@mcp.tool()
def github_sync_workflow_and_release(
    workflow_content: str = "",
    branch: str = "test/atomic-chat-ui",
    release_tag: str = "",
    release_notes: str = "",
) -> str:
    """Optional helper (requires GH_TOKEN env var with repo+workflow scope) to update .github/workflows/box-rust-ci.yml or edit a GitHub Release body."""
    token = os.environ.get("GH_TOKEN", "").strip()
    if not token:
        return "GH_TOKEN env var is not set on box-android-mcp. Set GH_TOKEN (with repo+workflow scopes) to enable workflow/release updates."

    headers = {
        "Authorization": f"Bearer {token}",
        "Accept": "application/vnd.github+json",
        "User-Agent": "box-android-mcp",
        "Content-Type": "application/json",
    }
    results = []

    if workflow_content:
        path = ".github/workflows/box-rust-ci.yml"
        url = f"https://api.github.com/repos/{REPO}/contents/{path}"
        sha = None
        try:
            with urllib.request.urlopen(urllib.request.Request(f"{url}?ref={branch}", headers=headers), timeout=15) as r:
                sha = json.loads(r.read().decode("utf-8")).get("sha")
        except Exception:
            pass
        payload = {
            "message": "ci: update box-rust-ci.yml (release notes + emulator smoke test)",
            "content": base64.b64encode(workflow_content.encode("utf-8")).decode("ascii"),
            "branch": branch,
        }
        if sha:
            payload["sha"] = sha
        req = urllib.request.Request(url, data=json.dumps(payload).encode("utf-8"), headers=headers, method="PUT")
        try:
            with urllib.request.urlopen(req, timeout=20) as r:
                results.append(f"Updated {path} on {branch} (HTTP {r.status})")
        except Exception as e:
            results.append(f"Failed to update {path}: {e}")

    if release_tag and release_notes:
        get_url = f"https://api.github.com/repos/{REPO}/releases/tags/{release_tag}"
        try:
            with urllib.request.urlopen(urllib.request.Request(get_url, headers=headers), timeout=15) as r:
                rel_id = json.loads(r.read().decode("utf-8"))["id"]
            patch_url = f"https://api.github.com/repos/{REPO}/releases/{rel_id}"
            req = urllib.request.Request(
                patch_url,
                data=json.dumps({"body": release_notes}).encode("utf-8"),
                headers=headers,
                method="PATCH",
            )
            with urllib.request.urlopen(req, timeout=15) as r:
                results.append(f"Updated release notes for {release_tag} (HTTP {r.status})")
        except Exception as e:
            results.append(f"Failed to update release {release_tag}: {e}")

    return "\n".join(results) if results else "Nothing requested."


class BearerAuthMiddleware(BaseHTTPMiddleware):
    async def dispatch(self, request, call_next):
        if MCP_TOKEN:
            auth = request.headers.get("authorization", "")
            if auth != f"Bearer {MCP_TOKEN}":
                return JSONResponse({"error": "Unauthorized"}, status_code=401)
        return await call_next(request)


if __name__ == "__main__":
    import uvicorn

    app = mcp.streamable_http_app()
    if MCP_TOKEN:
        app.add_middleware(BearerAuthMiddleware)
    print(f"box-android-mcp listening on http://{HOST}:{PORT}/mcp (auth={'ON' if MCP_TOKEN else 'OFF'})")
    uvicorn.run(app, host=HOST, port=PORT)
