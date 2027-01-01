#!/usr/bin/env bash
# Upgrade only an active service created by the 0.4.x installer.
set -euo pipefail
cd "$(dirname "$0")/.."
dest=/usr/local/bin/empathy-gram
db=/var/lib/empathy-gram/eg.sqlite
src=target/release/empathy-gram
[[ $(id -u) == 0 && -f $src && -x $dest && -f $db ]] || { echo "Expected an existing 0.4 installation. No changes made."; exit 1; }
systemctl is-active --quiet empathy-gram
python3 - "$db" <<'PY'
import sqlite3,sys
con=sqlite3.connect("file:"+sys.argv[1]+"?mode=ro",uri=True)
con.execute("SELECT id,primary_device,session FROM devices LIMIT 0")
con.execute("SELECT name,master FROM users LIMIT 0")
con.close()
PY
if cmp -s "$src" "$dest"; then echo "Already installed."; exit 0; fi
stage=$(mktemp -d /usr/local/bin/.eg-upgrade.XXXXXX)
cp -p "$dest" "$stage/previous"
install -m 755 "$src" "$stage/next"
recover(){
    trap - ERR INT TERM
    echo "Update failed. Restoring previous executable."
    mv -f "$stage/previous" "$dest"
    systemctl restart empathy-gram
    exit 1
}
trap recover ERR INT TERM
systemctl stop empathy-gram
mv -f "$stage/next" "$dest"
systemctl start empathy-gram
active=false
for attempt in {1..15}; do
    if curl --fail --max-time 2 -s -H 'Content-Type: application/json' --data '{"op":"sync"}' http://127.0.0.1:8787/v1 | grep -q '"error":"session"'; then
        active=true
        break
    fi
    sleep 1
done
"$active"
systemctl is-active --quiet empathy-gram
trap - ERR INT TERM
mv -f "$stage/previous" "$dest.previous"
rmdir "$stage"
echo "Updated. Existing users and Caddy configuration retained."
