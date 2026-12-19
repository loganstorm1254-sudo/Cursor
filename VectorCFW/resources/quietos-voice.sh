#!/bin/sh
# Point chipper at the on-robot listener. /data survives an update, and
# vic-cloud prefers this file over the one baked into the image.
SRC=/anki/data/assets/cozmo_resources/config/server_config.json
DST=/data/data/server_config.json
mkdir -p /data/data
if [ -f "$SRC" ]; then
  cp -f "$SRC" "$DST"
  chmod 644 "$DST"
fi
exit 0
