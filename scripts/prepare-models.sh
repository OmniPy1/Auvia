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

# Offline My Voice. Only ship the model, never demonstration voices.
mkdir -p app/build/personal-voice/assets/pocket
(
  cd app/build/personal-voice
  get_asset() {
    if ! echo "$2  $3" | sha256sum -c --status 2>/dev/null; then
      curl --retry 3 --max-time 240 -fsSL "https://github.com/k2-fsa/sherpa-onnx/releases/download/$1" -o "$3.part"
      echo "$2  $3.part" | sha256sum -c
      mv "$3.part" "$3"
    fi
  }
  get_asset v2.0.4/sherpa-onnx-static-link-onnxruntime-2.0.4.aar 0a8a733aeec4da28f0a22375606ee1c7d8b9c7125babd707a9a0d4e3a3975087 sherpa.aar
  get_asset tts-models/sherpa-onnx-pocket-tts-int8-2026-01-26.tar.bz2 f4da7c7bd465f7b91e89191487fe90504396a51d6f0bcf94d0787633e2657293 pocket.tar.bz2
  python3 - <<'PY'
import pathlib, shutil, tarfile, zipfile
# Keep the application ONNX Runtime and NDK shared runtime. The static
# Sherpa archive can also include compatibility copies under jni/.
with zipfile.ZipFile("sherpa.aar") as src, zipfile.ZipFile("speech.aar", "w") as dst:
    for info in src.infolist():
        if info.filename.startswith("jni/") and info.filename.endswith(("/libonnxruntime.so","/libc++_shared.so")):
            continue
        dst.writestr(info, src.read(info))

files=set("lm_flow.int8.onnx lm_main.int8.onnx encoder.onnx decoder.int8.onnx text_conditioner.onnx vocab.json token_scores.json".split())
with tarfile.open("pocket.tar.bz2", "r|bz2") as archive:
    for entry in archive:
        name=pathlib.PurePosixPath(entry.name).name
        if entry.isfile() and name in files:
            with archive.extractfile(entry) as src, open("assets/pocket/"+name, "wb") as dest:
                shutil.copyfileobj(src,dest)
            files.remove(name)
if files: raise SystemExit("Missing Pocket TTS assets " + repr(files))
PY
  if [[ -f /usr/share/common-licenses/Apache-2.0 ]]; then
    cp /usr/share/common-licenses/Apache-2.0 assets/pocket/Apache-2.0.txt
  else
    curl -fsSL --retry 3 https://www.apache.org/licenses/LICENSE-2.0.txt -o assets/pocket/Apache-2.0.txt
  fi
  printf '%s\n' 'sherpa-onnx v2.0.4, k2-fsa contributors (Apache-2.0). https://github.com/k2-fsa/sherpa-onnx' 'Pocket TTS by Kyutai, int8 ONNX conversion from k2-fsa. https://huggingface.co/kyutai/pocket-tts · https://creativecommons.org/licenses/by/4.0/' > assets/pocket/NOTICE.txt
)
