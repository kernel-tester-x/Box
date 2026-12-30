@echo off
setlocal
echo ==> Installing Python MCP packages...
pip install -r "%~dp0requirements.txt"

if "%BOX_MCP_TOKEN%"=="" (
  for /f %%i in ('python -c "import secrets; print(secrets.token_urlsafe(24))"') do set BOX_MCP_TOKEN=%%i
)

echo.
echo ======================================================
echo Connect your Moto G45 via USB (or adb connect IP:PORT)
echo Bearer Token (paste in Gemini MCP Auth header):
echo   %BOX_MCP_TOKEN%
echo ======================================================
echo.

start /b python "%~dp0server.py"
echo ==> Starting Cloudflare Tunnel (append /mcp to the trycloudflare.com URL below)...
cloudflared tunnel --url http://127.0.0.1:8765
