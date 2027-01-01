#!/usr/bin/env bash
# Sign only an owner-reviewed build on an owner-controlled workstation.
set +x
set -euo pipefail
umask 077
[[ ${CI:-false} != true && ${GITHUB_ACTIONS:-false} != true && -t 0 ]] || { echo "Trusted interactive terminal required." >&2; exit 1; }
dest=${1:?Supply a new absolute output directory outside the checkout}
[[ $dest == /* && ! -e $dest ]]
root=$(git rev-parse --show-toplevel)
cd "$root"
[[ -z $(git status --porcelain --untracked-files=no) ]]
[[ $(realpath -m "$dest") != "$root"/* ]]
keys="$HOME/.local/share/auvia-signing/personal"
store="$keys/auvia-personal.p12"
pin="$keys/certificate.sha256"
[[ -f $store && ! -L $store && -f $pin && ! -L $pin ]]
expected=$(cat "$pin")
[[ $expected =~ ^[a-f0-9]{64}$ && $expected == "$(cat docs/personal-certificate.sha256)" ]]
[[ $# == 1 || $# == 6 ]]
apk=${2:-app/build/outputs/apk/release/app-release-unsigned.apk}
signer="${ANDROID_HOME:?Android SDK required}/build-tools/35.0.0/apksigner"
tmp=$(mktemp -d)
trap 'unset OWNER_PASSWORD; rm -rf -- "$tmp"' EXIT
cp "$apk" "$tmp/input.apk"
bash .github/check-apk.sh personal "$tmp/input.apk" > "$tmp/metadata"
if [[ $# == 6 ]]; then
    [[ $(sha256sum "$tmp/input.apk" | cut -d' ' -f1) == "$3" ]]
    python3 .github/check-final-release.py --reviewed-local "$tmp/metadata" "$tmp/input.apk" "$4" "$5" "$6"
    printf 'workflowRun=%s\nunsignedSha256=%s\n' "$5" "$3" >> "$tmp/provenance"
else
    python3 .github/check-final-release.py "$tmp/metadata"
fi
cat "$tmp/metadata"
sha256sum "$tmp/input.apk"
read -rs -p "Personal signing password: " OWNER_PASSWORD
echo
export OWNER_PASSWORD
keytool -exportcert -keystore "$store" -alias auvia-personal -storetype PKCS12 -storepass:env OWNER_PASSWORD -file "$tmp/owner.der"
[[ $(sha256sum "$tmp/owner.der" | cut -d' ' -f1) == "$expected" ]]
"$signer" sign --ks "$store" --ks-key-alias auvia-personal --ks-pass env:OWNER_PASSWORD --key-pass env:OWNER_PASSWORD --out "$tmp/Auvia.apk" "$tmp/input.apk"
unset OWNER_PASSWORD
"$signer" verify --verbose --print-certs "$tmp/Auvia.apk" > "$tmp/certificate.txt"
grep -Fx "Number of signers: 1" "$tmp/certificate.txt"
grep -Fx "Signer #1 certificate SHA-256 digest: $expected" "$tmp/certificate.txt"
bash .github/check-apk.sh personal "$tmp/Auvia.apk" | diff "$tmp/metadata" -
if [[ $# == 6 ]]; then
    [[ $(git rev-parse HEAD) == "$6" && $(gh api repos/OmniPy1/Auvia/git/ref/heads/integration/auvia-1.0-final --jq .object.sha) == "$6" ]]
fi
mkdir "$dest"
cp "$tmp"/{Auvia.apk,metadata,certificate.txt} "$dest/"
git rev-parse HEAD > "$dest/checkout.txt"
if [[ $# == 6 ]]; then cat "$tmp/provenance" >> "$dest/checkout.txt"; fi
(cd "$dest" && sha256sum Auvia.apk metadata certificate.txt checkout.txt > SHA256SUMS)
