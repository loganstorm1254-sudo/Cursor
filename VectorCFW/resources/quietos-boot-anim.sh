#!/bin/sh
# Play the boot animation from the start of the early self-test. If that
# test fails it draws its own icon, so get off the screen.
/anki/bin/vic-bootAnim &
pid=$!
while kill -0 "$pid" 2>/dev/null; do
  if [ -e /dev/rampost_error ]; then
    kill "$pid" 2>/dev/null || true
    wait "$pid" 2>/dev/null || true
    exit 0
  fi
  sleep 0.2
done
wait "$pid"
