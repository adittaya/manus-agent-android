#!/bin/sh
# Sandbox entrypoint (runs inside PRoot)
set -e

export DISPLAY=:99
export HOME=/root
export CHROME_BIN=/usr/bin/chromium-browser

echo "Starting sandbox services…"

# Start Xvfb
Xvfb :99 -screen 0 1280x720x24 -ac +extension GLX &
sleep 1

# Start x11vnc
x11vnc -display :99 -forever -nopw -quiet -xkb -noxdamage -nosel -repeat &
sleep 1

# Start websockify (WebSocket proxy for VNC)
websockify --web /usr/share/novnc 6080 127.0.0.1:5900 &
sleep 1

# Start xterm on the display for visual feedback
xterm -display :99 -geometry 80x24+10+10 -fa 'Monospace' -fs 10 -bg '#1a1a1a' -fg '#ffffff' &

echo "Starting tool server…"
cd /sandbox
node server.js
