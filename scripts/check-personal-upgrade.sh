#!/usr/bin/env bash
# Read-only preflight. Never install, uninstall, sign or copy app data.
set -euo pipefail
apk=${1:?Supply the signed personal APK}
pin=${2:?Supply the trusted public certificate SHA-256 fingerprint file}
serial=${3:?Supply the adb device serial}
[[ -f "$apk" && -f "$pin" ]]
expected=$(tr -d '[:space:]:' < "$pin" | tr A-F a-f)
[[ "$expected" =~ ^[a-f0-9]{64}$ ]] || exit 1
check_identity() {
    local cert info
    cert=$(apksigner verify --print-certs "$1" | sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: //p')
    [[ "$cert" == "$expected" ]] || { echo "Unexpected signer" >&2; exit 1; }
    info=$(aapt dump badging "$1" | sed -n '1p')
    [[ "$info" == "package: name='dev.auvia.personal' "* ]] || { echo "Unexpected application ID" >&2; exit 1; }
    sed -n "s/.*versionCode='\\([0-9]*\\)'.*/\\1/p" <<< "$info"
}
new=$(check_identity "$apk")
[[ "$new" =~ ^[1-9][0-9]{0,9}$ ]]
device=(adb -s "$serial")
paths=$("${device[@]}" shell pm path dev.auvia.personal)
base=$(printf '%s\n' "$paths" | tr -d '\r' | sed -n 's/^package:\(\/data\/app\/.*\/base.apk\)$/\1/p')
[[ -n "$base" && "$base" != *$'\n'* ]] || { echo "No unique installed personal APK found. Verify migration separately."; exit 1; }
tmp=$(mktemp -d)
trap 'rm -f "$tmp/base.apk"; rmdir "$tmp"' EXIT
"${device[@]}" pull "$base" "$tmp/base.apk" >/dev/null
old=$(check_identity "$tmp/base.apk")
[[ "$old" =~ ^[1-9][0-9]{0,9}$ && "$new" -gt "$old" ]] || { echo "Version code must increase"; exit 1; }
echo "Personal package and pinned signer match. Version code $old -> $new. No installation performed."
