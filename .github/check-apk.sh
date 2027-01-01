#!/usr/bin/env bash
# Read APK identity from the actual release artifact, then compare against the
# checkout. Keep the production application ID invariant across candidates.
set -euo pipefail
mode=${1:?Usage: check-apk.sh candidate|owner|personal APK}
apk=${2:?Missing APK path}
[[ "$mode" == candidate || "$mode" == owner || "$mode" == personal ]] || { echo "Unknown APK mode: $mode" >&2; exit 1; }
aapt="$ANDROID_HOME/build-tools/35.0.0/aapt"
badging=$("$aapt" dump badging "$apk")
package_line=$(grep '^package: ' <<< "$badging")
package_name=$(sed -nE "s/^package: name='([^']+)'.*$/\1/p" <<< "$package_line")
version_code=$(sed -nE "s/.*[[:space:]]versionCode='([^']+)'.*$/\1/p" <<< "$package_line")
version_name=$(sed -nE "s/.*[[:space:]]versionName='([^']+)'.*$/\1/p" <<< "$package_line")

# Each declaration must have exactly one literal value, helping detect stale
# output or inadvertent changes to the build identity before upload.
build_file=app/build.gradle.kts
expected_code=$(sed -nE 's/^[[:space:]]*versionCode[[:space:]]*=[[:space:]]*([0-9]+)[[:space:]]*$/\1/p' "$build_file")
expected_name=$(sed -nE 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"([0-9]+\.[0-9]+\.[0-9]+)"[[:space:]]*$/\1/p' "$build_file")
expected_package=dev.auvia
if [[ "$mode" == candidate ]]; then
    suffix=.candidate262
    if [[ -n "${GITHUB_RUN_ID+x}" || -n "${GITHUB_RUN_ATTEMPT+x}" ]]; then
        [[ "${GITHUB_RUN_ID:-}" =~ ^[1-9][0-9]*$ && "${GITHUB_RUN_ATTEMPT:-}" =~ ^[1-9][0-9]{0,5}$ ]] || exit 1
        printf -v suffix '.candidate%s%06d' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT"
    fi
    expected_package+="${suffix}"
elif [[ "$mode" == personal ]]; then
    expected_package+=".personal"
fi
[[ "$version_code" =~ ^[1-9][0-9]*$ && "$version_name" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || {
    echo "Invalid APK version metadata" >&2; exit 1;
}
if [[ "$package_name" != "$expected_package" || "$version_code" != "$expected_code" || "$version_name" != "$expected_name" ]]; then
    printf 'APK identity mismatch: got %s %s (%s), expected %s %s (%s)\n' \
      "$package_name" "$version_name" "$version_code" "$expected_package" "$expected_name" "$expected_code" >&2
    exit 1
fi
if grep -q '^application-debuggable' <<< "$badging"; then
    echo "Unexpected debuggable release APK" >&2
    exit 1
fi
printf 'package=%s\nversionName=%s\nversionCode=%s\n' "$package_name" "$version_name" "$version_code"
