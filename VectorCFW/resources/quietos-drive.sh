#!/bin/sh
# Serve the controller dashboard on https://ROBOT-IP:8214.
set -eu

DIR=/data/data/quietos-drive
mkdir -p "$DIR"
IP=$(ip -4 -o addr show scope global 2>/dev/null | awk '{print $4}' | cut -d/ -f1 | head -n 1)
if [ -z "$IP" ]; then
  IP=127.0.0.1
fi

if [ ! -f "$DIR/cert.pem" ] || [ ! -f "$DIR/key.pem" ] || [ ! -f "$DIR/ip" ] || [ "$(cat "$DIR/ip")" != "$IP" ]; then
  openssl req -x509 -newkey rsa:2048 -sha256 -days 3650 -nodes \
    -keyout "$DIR/key.pem" \
    -out "$DIR/cert.pem" \
    -subj "/CN=$IP" \
    -addext "subjectAltName=IP:$IP,DNS:localhost" >/dev/null 2>&1 \
  || openssl req -x509 -newkey rsa:2048 -sha256 -days 3650 -nodes \
    -keyout "$DIR/key.pem" \
    -out "$DIR/cert.pem" \
    -subj "/CN=$IP" >/dev/null 2>&1
  echo "$IP" > "$DIR/ip"
  chmod 600 "$DIR/key.pem"
  chmod 644 "$DIR/cert.pem"
fi

exec /anki/bin/quietos-drive -cert "$DIR/cert.pem" -key "$DIR/key.pem" -https :8214 -engine 127.0.0.1:8216
