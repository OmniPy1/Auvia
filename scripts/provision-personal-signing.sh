#!/usr/bin/env bash
# Run on your own trusted computer, never in an Actions runner or chat workspace.
set +x
set -euo pipefail
umask 077
repo=OmniPy1/Auvia
environment=auvia-owner
dir="$HOME/.local/share/auvia-signing/personal"
store="$dir/auvia-personal.p12"
pin="$dir/certificate.sha256"
alias=auvia-personal
mode=${1:-}
fail() { echo "$*" >&2; exit 1; }
[[ "$mode" == create || "$mode" == link ]] || fail "Usage: $0 create|link"
[[ "${CI:-false}" != true && "${GITHUB_ACTIONS:-false}" != true ]] || fail "Run only on your trusted personal computer."
[[ -t 0 || -t 1 ]] || fail "A local interactive terminal is required."
command -v keytool >/dev/null || fail "Install JDK 17 or newer first."
digest() {
    if command -v sha256sum >/dev/null; then sha256sum "$1" | cut -d' ' -f1
    else shasum -a 256 "$1" | cut -d' ' -f1
    fi
}
read_password() {
    IFS= read -rs -p "Enter the personal key passphrase: " PASSWORD </dev/tty
    printf '\n' >/dev/tty
    [[ ${#PASSWORD} -ge 20 ]] || fail "Use a unique passphrase of at least 20 characters."
    export PASSWORD
}
tmp=""
trap 'unset PASSWORD; if [[ -n "$tmp" ]]; then rm -f -- "$tmp"; fi' EXIT
if [[ "$mode" == create ]]; then
    mkdir -p "$(dirname "$dir")"
    mkdir -m 700 "$dir" || fail "Signing directory already exists. Never replace a personal signing key."
    if command -v git >/dev/null && git -C "$dir" rev-parse --is-inside-work-tree >/dev/null 2>&1; then
        fail "Signing directory must be outside all repositories."
    fi
    read_password
    IFS= read -rs -p "Confirm the passphrase: " confirm </dev/tty
    printf '\n' >/dev/tty
    [[ "$PASSWORD" == "$confirm" ]] || fail "Passphrases do not match."
    unset confirm
    keytool -genkeypair -keystore "$store" -storetype PKCS12 -alias "$alias" \
        -dname "CN=Auvia Personal" -keyalg RSA -keysize 3072 -validity 10000 \
        -storepass:env PASSWORD -keypass:env PASSWORD
    tmp=$(mktemp)
    keytool -exportcert -storetype PKCS12 -keystore "$store" -storepass:env PASSWORD -alias "$alias" -file "$tmp"
    digest "$tmp" > "$pin"
    printf 'Public certificate SHA-256: %s\n' "$(cat "$pin")"
    echo "Keep the encrypted PKCS12 file in $dir and in a separate encrypted backup."
    echo "Keep the passphrase separately in your password manager. Run link only after backing up."
    exit 0
fi

[[ -f "$store" && -f "$pin" && ! -L "$store" && ! -L "$pin" ]] || fail "No local key to link. Run create or restore your original personal key from backup."
command -v gh >/dev/null || fail "Install the GitHub CLI and sign in with your repository administrator account."
export GH_HOST=github.com
gh auth status --hostname github.com >&2
[[ "$(gh repo view "$repo" --json isPrivate,viewerPermission --jq '(.isPrivate and .viewerPermission == "ADMIN")')" == true ]] || fail "Repository must remain private and your account must have administrator access."
policy=$(gh api "repos/$repo/environments/$environment" --jq '.deployment_branch_policy.custom_branch_policies')
[[ "$policy" == true ]] || fail "Create or configure the auvia-owner environment in GitHub Settings with selected deployment branches."
branches=$(gh api --paginate "repos/$repo/environments/$environment/deployment-branch-policies" --jq '.branch_policies[] | .name')
[[ "$branches" == main ]] || fail "auvia-owner must permit only the exact main branch (no wildcard or tags)."
read_password
tmp=$(mktemp)
keytool -exportcert -storetype PKCS12 -keystore "$store" -storepass:env PASSWORD -alias "$alias" -file "$tmp"
fingerprint=$(digest "$tmp")
[[ "$fingerprint" =~ ^[a-f0-9]{64}$ && "$fingerprint" == "$(cat "$pin")" ]] || fail "Local certificate does not match the saved public pin. Stop and recover the original key."
secret_names=$(gh secret list --env "$environment" --repo "$repo" --json name --jq '.[].name')
remote_pin=$(gh variable list --env "$environment" --repo "$repo" --json name,value --jq '.[] | select(.name == "AUVIA_PERSONAL_SHA256") | .value')
has_secret() { grep -Fxq "$1" <<< "$secret_names"; }
if [[ -n "$remote_pin" ]]; then
    [[ "$remote_pin" == "$fingerprint" ]] || fail "Existing GitHub personal signer has a different certificate. Never overwrite it."
elif has_secret AUVIA_PERSONAL_P12 || has_secret AUVIA_PERSONAL_PASSWORD; then
    fail "Existing personal secret without a pinned certificate. Stop and investigate; do not replace."
fi
printf 'Public certificate SHA-256: %s\n' "$fingerprint"
printf 'Type BACKED UP to confirm you safely stored the encrypted key and its separate passphrase: ' >/dev/tty
IFS= read -r consent </dev/tty
[[ "$consent" == "BACKED UP" ]] || fail "No changes were made to GitHub."
if [[ -z "$remote_pin" ]]; then
    printf '%s' "$fingerprint" | gh variable set AUVIA_PERSONAL_SHA256 --env "$environment" --repo "$repo"
fi
if ! has_secret AUVIA_PERSONAL_P12; then
    base64 < "$store" | tr -d '\r\n' | gh secret set AUVIA_PERSONAL_P12 --env "$environment" --repo "$repo"
fi
if ! has_secret AUVIA_PERSONAL_PASSWORD; then
    printf '%s' "$PASSWORD" | gh secret set AUVIA_PERSONAL_PASSWORD --env "$environment" --repo "$repo"
fi
unset PASSWORD
echo "Personal signer configured. Existing secrets were not overwritten."
echo "Run Android verification from main with stable=true and publish=false for verification."
