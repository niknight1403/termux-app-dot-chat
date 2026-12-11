#!/usr/bin/env bash
# Verify candidate APKs against a production certificate fingerprint obtained
# independently from a trusted previous production APK. Never read a keystore.
set -euo pipefail
if (($# < 3)); then
  echo 'Usage: verify-release-signer.sh APK_SIGNER EXPECTED_SHA256 APK [APK...]' >&2
  exit 2
fi
signer=$1
expected=${2,,}
shift 2
[[ -x "$signer" && "$expected" =~ ^[0-9a-f]{64}$ ]] || { echo 'Missing trusted signer reference.' >&2; exit 2; }
# Public certificate from app/testkey_untrusted.jks, never valid in this lane.
[[ "$expected" != b6da01480eefd5fbf2cd3771b8d1021ec791304bdd6c4bf41d3faabad48ee5e1 ]] ||
  { echo 'Debug/QA certificate is not a production reference.' >&2; exit 2; }
for apk in "$@"; do
  [[ -f "$apk" ]] || { echo 'Expected APK missing.' >&2; exit 2; }
  info=$("$signer" verify --print-certs "$apk")
  mapfile -t digests < <(printf '%s\n' "$info" | sed -nE 's/^Signer #[0-9]+ certificate SHA-256 digest: ([[:xdigit:]]{64})$/\1/p')
  if ((${#digests[@]} != 1)) || [[ "${digests[0],,}" != "$expected" ]]; then
    echo "::error::APK production signer did not match the independent reference." >&2
    exit 1
  fi
  printf 'Trusted signer confirmed: %s\n' "${apk##*/}"
done
