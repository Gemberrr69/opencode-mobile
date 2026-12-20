#!/usr/bin/env bash
# Shows a QR code that the OpenCode Mobile app scans to connect to this server in one step.
#
#   ./opencode-qr.sh <server-url> [username] [password]
#   ./opencode-qr.sh https://my-server.example.com opencode MyPassword
#   ./opencode-qr.sh http://192.168.1.10:4096            # no password
#
# The password defaults to $OPENCODE_SERVER_PASSWORD. Anyone who sees the QR code gets full access
# to your server, so don't share screenshots of it.
set -euo pipefail

url="${1:-}"
user="${2:-opencode}"
pass="${3:-${OPENCODE_SERVER_PASSWORD:-}}"
if [ -z "$url" ]; then
  echo "usage: $0 <server-url> [username] [password]" >&2
  exit 1
fi

enc() { python3 -c 'import sys, urllib.parse; print(urllib.parse.quote(sys.argv[1], safe=""))' "$1"; }

link="opencode-mobile://connect?url=$(enc "$url")&user=$(enc "$user")"
[ -n "$pass" ] && link="$link&password=$(enc "$pass")"

if command -v qrencode >/dev/null 2>&1; then
  qrencode -t ansiutf8 "$link"
elif python3 -c 'import qrcode' 2>/dev/null; then
  python3 -c 'import sys, qrcode; q = qrcode.QRCode(border=2); q.add_data(sys.argv[1]); q.print_ascii(invert=True)' "$link"
else
  echo "Install qrencode (apt install qrencode / brew install qrencode) or 'pip install qrcode' to see the QR code." >&2
fi
echo
echo "Scan it in OpenCode Mobile: 'Scan QR code' on the connect screen."
echo "Link: $link"
