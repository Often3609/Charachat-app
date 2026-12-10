#!/bin/sh
# Termux: sh push.sh "what changed"   -> commits and pushes. Asks for your GitHub token (hidden, never saved).
git add -A && git commit -qm "${1:-update}"
R=$(git remote get-url origin | sed -E 's#https://([^@/]*@)?##')
printf "GitHub token (hidden): "; stty -echo; read T; stty echo; echo
git push "https://$(echo "$R" | cut -d/ -f2):${T}@${R}" HEAD:main && echo "Pushed."
