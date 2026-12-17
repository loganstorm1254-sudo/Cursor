#!/bin/sh
# Shorten the memory of distance-sensor and cliff marks so a small space
# does not fill with walls that block every path.
INI=/data/data/com.anki.victor/cache/consoleVarsEngine.ini

mkdir -p /data/data/com.anki.victor/cache
touch "$INI"
tmp=/tmp/quietos-consoleVarsEngine.ini
grep -v -E '^(ProxTimeout_ms|CliffTimeout_ms)[[:space:]]*=' "$INI" > "$tmp" || true
cat >> "$tmp" << 'EOF'
ProxTimeout_ms=30000
CliffTimeout_ms=180000
EOF
mv "$tmp" "$INI"
chmod 644 "$INI"
exit 0
