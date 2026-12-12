#!/usr/bin/env bash
# Checks the release key before the long build (docs/release-process.md): the keystore secret decodes, is a PKCS12
# keystore that opens with its password, holds a private key under the alias the build signs with, and that key's
# certificate is one listed in the fingerprint file. Nothing is signed here; the decoded keystore is deleted on exit.
# Usage: ORBISLINKTV_KEYSTORE_BASE64=… ORBISLINKTV_KEYSTORE_PASSWORD=… check-release-key.sh <fingerprint file>
set -euo pipefail

alias=orbislinktv # app/build.gradle.kts signs with this alias
expected_file=${1:?usage: check-release-key.sh <fingerprint file>}

fail() {
    echo "::error::$1"
    if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then printf '### Release stopped\n\n%s\n' "$1" >> "$GITHUB_STEP_SUMMARY"; fi
    exit 1
}

missing=""
[ -n "${ORBISLINKTV_KEYSTORE_BASE64:-}" ] || missing="$missing ORBISLINKTV_KEYSTORE_BASE64"
[ -n "${ORBISLINKTV_KEYSTORE_PASSWORD:-}" ] || missing="$missing ORBISLINKTV_KEYSTORE_PASSWORD"
[ -z "$missing" ] || fail "Missing release signing secrets:$missing. Nothing was built, signed or published."

umask 077
ks=$(mktemp)
trap 'rm -f "$ks"' EXIT
printf '%s' "$ORBISLINKTV_KEYSTORE_BASE64" | tr -d ' \t\r\n' | base64 -d > "$ks" 2>/dev/null ||
    fail "ORBISLINKTV_KEYSTORE_BASE64 is not valid base64 (encode the keystore file as in docs/release-process.md)."

keytool() { command keytool -J-Duser.language=en "$@" -keystore "$ks" -storepass:env ORBISLINKTV_KEYSTORE_PASSWORD; }

if ! listing=$(keytool -list -v 2>&1); then
    if grep -qi 'password was incorrect' <<<"$listing"; then
        fail "The keystore does not open with ORBISLINKTV_KEYSTORE_PASSWORD. Check the password secret."
    fi
    fail "ORBISLINKTV_KEYSTORE_BASE64 does not decode to a keystore (keytool: $(grep -m1 -i 'error' <<<"$listing" | cut -c1-200 || echo unknown error)). Encode the keystore file again as in docs/release-process.md."
fi
type=$(sed -n 's/^Keystore type: *//p' <<<"$listing" | head -n1)
[ "$type" = PKCS12 ] || fail "The keystore is ${type:-of an unknown type}, not PKCS12. Convert it as in docs/release-process.md."

if ! entry=$(keytool -list -v -alias "$alias" 2>&1); then
    found=$(sed -n 's/^Alias name: *//p' <<<"$listing" | paste -sd, -)
    fail "The keystore has no entry with alias '$alias' (found: ${found:-none}). Rename it as in docs/release-process.md."
fi
grep -q '^Entry type: PrivateKeyEntry' <<<"$entry" || fail "The '$alias' entry is not a private key."
# Gradle signs with keyPassword = storePassword (app/build.gradle.kts): the key itself must open with it too.
command keytool -J-Duser.language=en -certreq -alias "$alias" -keystore "$ks" -storepass:env ORBISLINKTV_KEYSTORE_PASSWORD \
    -keypass:env ORBISLINKTV_KEYSTORE_PASSWORD -file /dev/null </dev/null >/dev/null 2>&1 ||
    fail "The '$alias' key does not open with ORBISLINKTV_KEYSTORE_PASSWORD (PKCS12 needs one password for the keystore and the key)."

# The first SHA256 line is the signing certificate itself (the rest of the chain follows it).
actual=$(sed -n 's/^[[:space:]]*SHA256: *//p' <<<"$entry" | head -n1 | tr -d ': ' | tr 'A-F' 'a-f')
[ ${#actual} -eq 64 ] || fail "Could not read the certificate fingerprint of '$alias'."

# Same format as scripts/release-manifest.py: one fingerprint per line, AB:CD:… or plain hex, # starts a comment.
[ -f "$expected_file" ] || fail "$expected_file is missing."
expected=$(sed 's/#.*//' "$expected_file" | tr -d ': \t\r' | tr 'A-F' 'a-f' | grep -E '^[0-9a-f]{64}$' || true)
[ -n "$expected" ] || fail "$expected_file lists no SHA-256 fingerprint."
grep -qx "$actual" <<<"$expected" ||
    fail "The key's certificate SHA-256 ($actual) is not the one in $expected_file. This is not the release key."

echo "Release key OK: PKCS12, alias '$alias', certificate SHA-256 matches $expected_file."
