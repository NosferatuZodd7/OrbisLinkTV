#!/usr/bin/env bash
# Tests scripts/check-release-key.sh with throwaway keystores made here (never the real key). Needs a JDK.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
check="$here/check-release-key.sh"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
pass=0

gen() { # <file> <type> <alias> <password>
    keytool -J-Duser.language=en -genkeypair -keystore "$1" -storetype "$2" -alias "$3" -storepass "$4" -keypass "$4" \
        -keyalg RSA -keysize 2048 -validity 2 -dname "CN=throwaway" >/dev/null 2>&1
}
b64() { base64 -w0 "$1"; }
# <name> <expected exit> <expected message part> [VAR=value ...] : runs the check with exactly those variables
expect() {
    local name=$1 want=$2 part=$3 out code=0
    shift 3
    out=$(env -u ORBISLINKTV_KEYSTORE_BASE64 -u ORBISLINKTV_KEYSTORE_PASSWORD -u GITHUB_STEP_SUMMARY "$@" \
        bash "$check" "$fp" 2>&1) || code=$?
    if [ "$code" != "$want" ] || ! grep -qF -- "$part" <<<"$out"; then
        echo "FAIL $name: exit $code (want $want), output:"; echo "$out"; exit 1
    fi
    pass=$((pass + 1))
}

gen "$tmp/ok.p12" PKCS12 orbislinktv secret-one
gen "$tmp/alias.p12" PKCS12 other secret-one
gen "$tmp/old.jks" JKS orbislinktv secret-one
# The throwaway certificate's fingerprint, written the way .github/release-cert-sha256.txt is (colons, comment, CRLF).
sha=$(keytool -J-Duser.language=en -list -v -keystore "$tmp/ok.p12" -storepass secret-one -alias orbislinktv 2>/dev/null |
    sed -n 's/^[[:space:]]*SHA256: *//p' | head -n1)
fp="$tmp/fingerprint.txt"
printf '# throwaway\r\n%s\r\n' "$sha" > "$fp"
ok=$(b64 "$tmp/ok.p12")

expect "both secrets missing" 1 "ORBISLINKTV_KEYSTORE_BASE64 ORBISLINKTV_KEYSTORE_PASSWORD"
expect "password missing" 1 "Missing release signing secrets: ORBISLINKTV_KEYSTORE_PASSWORD" \
    ORBISLINKTV_KEYSTORE_BASE64="$ok"
expect "not base64" 1 "is not valid base64" \
    ORBISLINKTV_KEYSTORE_BASE64='@@@not base64@@@' ORBISLINKTV_KEYSTORE_PASSWORD=secret-one
expect "wrong password" 1 "does not open with ORBISLINKTV_KEYSTORE_PASSWORD" \
    ORBISLINKTV_KEYSTORE_BASE64="$ok" ORBISLINKTV_KEYSTORE_PASSWORD=wrong-password
expect "truncated keystore" 1 "does not decode to a keystore" \
    ORBISLINKTV_KEYSTORE_BASE64="$(head -c 200 "$tmp/ok.p12" | base64 -w0)" ORBISLINKTV_KEYSTORE_PASSWORD=secret-one
# keytool cannot make a PKCS12 whose key has its own password; the KeyStore API can (jshell comes with the JDK).
cat > "$tmp/keypass.jsh" <<JSH
var ks = java.security.KeyStore.getInstance("PKCS12");
try (var in = new java.io.FileInputStream("$tmp/ok.p12")) { ks.load(in, "secret-one".toCharArray()); }
ks.setKeyEntry("orbislinktv", ks.getKey("orbislinktv", "secret-one".toCharArray()), "secret-two".toCharArray(),
    ks.getCertificateChain("orbislinktv"));
try (var out = new java.io.FileOutputStream("$tmp/keypass.p12")) { ks.store(out, "secret-one".toCharArray()); }
/exit
JSH
jshell -q "$tmp/keypass.jsh" >/dev/null 2>&1
expect "key with its own password" 1 "key does not open with ORBISLINKTV_KEYSTORE_PASSWORD" \
    ORBISLINKTV_KEYSTORE_BASE64="$(b64 "$tmp/keypass.p12")" ORBISLINKTV_KEYSTORE_PASSWORD=secret-one
expect "JKS keystore" 1 "not PKCS12" \
    ORBISLINKTV_KEYSTORE_BASE64="$(b64 "$tmp/old.jks")" ORBISLINKTV_KEYSTORE_PASSWORD=secret-one
expect "wrong alias" 1 "no entry with alias 'orbislinktv' (found: other)" \
    ORBISLINKTV_KEYSTORE_BASE64="$(b64 "$tmp/alias.p12")" ORBISLINKTV_KEYSTORE_PASSWORD=secret-one
# The right certificate under the right alias, but only the certificate: it cannot sign.
keytool -J-Duser.language=en -exportcert -keystore "$tmp/ok.p12" -storepass secret-one -alias orbislinktv \
    -file "$tmp/ok.cer" >/dev/null 2>&1
keytool -J-Duser.language=en -importcert -noprompt -keystore "$tmp/certonly.p12" -storetype PKCS12 \
    -storepass secret-one -alias orbislinktv -file "$tmp/ok.cer" >/dev/null 2>&1
expect "certificate without its key" 1 "is not a private key" \
    ORBISLINKTV_KEYSTORE_BASE64="$(b64 "$tmp/certonly.p12")" ORBISLINKTV_KEYSTORE_PASSWORD=secret-one
expect "matching key" 0 "Release key OK" \
    ORBISLINKTV_KEYSTORE_BASE64="$ok" ORBISLINKTV_KEYSTORE_PASSWORD=secret-one
expect "base64 with line breaks and CR" 0 "Release key OK" \
    ORBISLINKTV_KEYSTORE_BASE64="$(base64 -w60 "$tmp/ok.p12" | sed 's/$/\r/')" ORBISLINKTV_KEYSTORE_PASSWORD=secret-one
# The repository's real fingerprint: a throwaway key must never pass as the release key.
fp="$here/../.github/release-cert-sha256.txt"
expect "not the release key" 1 "This is not the release key" \
    ORBISLINKTV_KEYSTORE_BASE64="$ok" ORBISLINKTV_KEYSTORE_PASSWORD=secret-one
fp="$tmp/empty.txt"
printf '# nothing yet\n' > "$fp"
expect "no fingerprint listed" 1 "lists no SHA-256 fingerprint" \
    ORBISLINKTV_KEYSTORE_BASE64="$ok" ORBISLINKTV_KEYSTORE_PASSWORD=secret-one

echo "check-release-key.sh: $pass cases passed"
