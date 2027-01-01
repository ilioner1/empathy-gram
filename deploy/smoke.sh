#!/usr/bin/env bash
set -euo pipefail
test "$#" -eq 1
answer=$(curl --fail --max-time 15 -sS -H 'Content-Type: application/json' --data '{"op":"sync"}' "https://$1/v1")
test "$answer" = '{"error":"session"}'
echo "HTTPS reached the relay and anonymous access was refused."
