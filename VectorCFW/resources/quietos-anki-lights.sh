#!/bin/sh
# Keep the original Vector backpack light flag in place.
# This image uses those lights even without the flag: charging is the stock green climb.
mkdir -p /data/data
touch /data/data/enableankilights
chmod 644 /data/data/enableankilights
exit 0
