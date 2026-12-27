#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
rev=fd36a77cf9f29abaabf0ab43dbd0667110077e15
src=app/build/llama-src
if [[ ! -f "$src/CMakeLists.txt" || "$(cat "$src/.revision" 2>/dev/null || true)" != "$rev" ]]; then
  mkdir -p app/build
  tmp="$(mktemp -d app/build/llama.XXXXXX)"
  trap 'rm -rf "$tmp"' EXIT
  git init --quiet "$tmp"
  git -C "$tmp" fetch --depth=1 https://github.com/ggml-org/llama.cpp.git "$rev"
  git -C "$tmp" checkout --quiet --detach "$rev"
  test "$(git -C "$tmp" rev-parse HEAD)" = "$rev"
  echo "$rev" > "$tmp/.revision"
  rm -rf "$src"
  mv "$tmp" "$src"
fi
if [[ "${1:-}" == "--test" ]]; then
  dest=app/src/androidTest/assets/stories.gguf
  mkdir -p "$(dirname "$dest")"
  curl --retry 3 --max-time 120 -fLsS https://huggingface.co/ggml-org/models-moved/resolve/main/tinyllamas/stories260K.gguf -o "$dest"
  echo "270cba1bd5109f42d03350f60406024560464db173c0e387d91f0426d3bd256d  $dest" | sha256sum -c
fi
