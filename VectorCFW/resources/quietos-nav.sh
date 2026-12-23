#!/bin/sh
# Drop the shortened distance-sensor and cliff timeouts so movement
# uses the original Vector map memory again.
INI=/data/data/com.anki.victor/cache/consoleVarsEngine.ini

mkdir -p /data/data/com.anki.victor/cache
touch "$INI"
tmp=/tmp/quietos-consoleVarsEngine.ini
grep -v -E '^(ProxTimeout_ms|CliffTimeout_ms)[[:space:]]*=' "$INI" > "$tmp" || true
mv "$tmp" "$INI"
chmod 644 "$INI"
exit 0
