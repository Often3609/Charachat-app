#!/bin/sh
# Run after the tunnel starts:  sh update_url.sh https://xxxx.trycloudflare.com
[ -z "$1" ] && { echo "Usage: sh update_url.sh <https-address>"; exit 1; }
printf '{"url": "%s"}\n' "$1" > server.json
sh "$(dirname "$0")/push.sh" "server address" && echo "Published. Apps pick it up within a few minutes."
