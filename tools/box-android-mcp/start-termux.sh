#!/data/data/com.termux/files/usr/bin/bash
set -e

echo "==> Installing dependencies in Termux..."
pkg update -y
pkg install -y python android-tools cloudflared

echo "==> Installing Python MCP packages..."
pip install -r "$(dirname "$0")/requirements.txt"

if [ -z "${BOX_MCP_TOKEN}" ]; then
  export BOX_MCP_TOKEN=$(python3 -c "import secrets; print(secrets.token_urlsafe(24))")
fi

echo ""
echo "======================================================"
echo "1. Enable Developer Options -> Wireless Debugging on your phone."
echo "2. Pair once if needed:  adb pair 127.0.0.1:<PAIR_PORT>"
echo "3. Connect ADB:          adb connect 127.0.0.1:<CONNECT_PORT>"
echo ""
echo "Bearer Token (paste in Gemini MCP Auth header):"
echo "  ${BOX_MCP_TOKEN}"
echo "======================================================"
echo ""

python3 "$(dirname "$0")/server.py" &
SERVER_PID=$!
trap "kill $SERVER_PID 2>/dev/null || true" EXIT

echo "==> Starting Cloudflare Tunnel (append /mcp to the trycloudflare.com URL below)..."
cloudflared tunnel --url http://127.0.0.1:8765
