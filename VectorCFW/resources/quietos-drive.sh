#!/bin/sh
# Serve the controller dashboard on http://ROBOT-IP:8214.
set -eu
exec /anki/bin/quietos-drive -http :8214 -engine 127.0.0.1:8216
