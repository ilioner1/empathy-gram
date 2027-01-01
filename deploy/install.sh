#!/usr/bin/env bash
# Usage: sudo bash deploy/install.sh chat.example.org
set -euo pipefail
export LC_ALL=C
cd "$(dirname "$0")/.."
domain=${1:-}
[[ $(id -u) == 0 && -t 1 ]] || { echo "Run interactively as root"; exit 1; }
[[ $domain =~ ^([a-z0-9][a-z0-9-]{0,62}\.)+[a-z]{2,63}$ && $domain != chat.example.org ]] || { echo 'Use your real DNS hostname.'; exit 1; }
for tool in systemctl runuser useradd caddy; do command -v "$tool" >/dev/null || { echo "Missing $tool"; exit 1; }; done
test -f target/release/empathy-gram
test -f /etc/caddy/Caddyfile
if [[ -e /etc/caddy/empathy-gram.caddy || -e /etc/systemd/system/empathy-gram.service || -e /var/lib/empathy-gram/eg.sqlite || -e /usr/local/bin/empathy-gram ]]; then
    echo 'Existing installation detected. No files overwritten.'; exit 1
fi
if grep -Fq "$domain" /etc/caddy/Caddyfile; then echo 'Domain already configured. Inspect Caddy configuration first.'; exit 1; fi
temp=$(mktemp -d)
trap 'rm -f "$temp/Caddyfile" "$temp/site"; rmdir "$temp"' EXIT
sed "s/chat.example.org/$domain/" deploy/Caddyfile > "$temp/site"
cp /etc/caddy/Caddyfile "$temp/Caddyfile"
printf '\n' >> "$temp/Caddyfile"
cat "$temp/site" >> "$temp/Caddyfile"
caddy validate --adapter caddyfile --config "$temp/Caddyfile"
if ! id empathy-gram >/dev/null 2>&1; then
    useradd --system --user-group --no-create-home --shell /usr/sbin/nologin empathy-gram
fi
install -d -o empathy-gram -g empathy-gram -m 700 /var/lib/empathy-gram
install -m 755 target/release/empathy-gram /usr/local/bin/empathy-gram
install -m 644 deploy/empathy-gram.service /etc/systemd/system/
install -m 644 "$temp/site" /etc/caddy/empathy-gram.caddy
umask 077
runuser -u empathy-gram -- env EG_DATA=/var/lib/empathy-gram /usr/local/bin/empathy-gram init
systemctl daemon-reload
systemctl enable --now empathy-gram
cp -a /etc/caddy/Caddyfile "/etc/caddy/Caddyfile.before-eg-$(date +%s)"
printf '\nimport /etc/caddy/empathy-gram.caddy\n' >> /etc/caddy/Caddyfile
caddy validate --config /etc/caddy/Caddyfile
systemctl reload caddy
systemctl is-active empathy-gram caddy
