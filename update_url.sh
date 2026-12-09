#!/bin/sh
# Run in Termux inside your app repo clone after the tunnel starts:  sh update_url.sh https://xxxx.trycloudflare.com
[ -z "$1" ] && { echo "Usage: sh update_url.sh <https-address>"; exit 1; }
printf '{"url": "%s"}\n' "$1" > server.json
git add server.json && git commit -qm "server address" && git push -q && echo "Published. Apps pick it up within a few minutes."
