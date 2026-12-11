#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Checks a signed release APK and writes what the in-app updater needs next to it (ADR-0003 §3, §6).

  scripts/release-manifest.py <apk> <tag> <expected-certs-file> <out-dir>

Fail-closed: exits non-zero, and writes nothing, unless
  - apksigner verifies the APK and its signer certificates are exactly the ones in <expected-certs-file>
    (SHA-256, one per line, `AB:CD:…` or plain hex; `#` starts a comment);
  - aapt2 reads the package name, and versionName / versionCode are the ones <tag> gives (ADR-0003 §5).
Then writes <out-dir>/OrbisLinkTV-<version>.apk, its .sha256 (sha256sum format) and update-manifest.json.
"""
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys

PACKAGE = "io.github.nosferatuzodd7.orbislinktv"
TAG = re.compile(r"v(\d{1,3})\.(\d{1,3})\.(\d{1,3})(?:-dev\.(\d{1,5}))?")


def fail(message):
    sys.exit(f"release-manifest: {message}")


def version_code(tag):
    m = TAG.fullmatch(tag)
    if not m:
        fail(f"{tag} is not vX.Y.Z or vX.Y.Z-dev.N")
    major, minor, patch = (int(g) for g in m.groups()[:3])
    dev = int(m.group(4)) if m.group(4) is not None else None
    if major > 20 or minor > 99 or patch > 99 or (dev is not None and dev > 9998):
        fail(f"{tag} is outside the versionCode range")
    return major * 10**8 + minor * 10**6 + patch * 10**4 + (9999 if dev is None else dev)


def tool(name):
    root = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or "/opt/android-sdk"
    versions = sorted(os.listdir(os.path.join(root, "build-tools")), key=lambda v: [int(x) for x in re.findall(r"\d+", v)])
    path = os.path.join(root, "build-tools", versions[-1], name)
    if not os.path.exists(path):
        fail(f"{name} not found in {root}/build-tools")
    return path


def normalise(cert):
    cert = cert.replace(":", "").strip().lower()
    return cert if re.fullmatch(r"[0-9a-f]{64}", cert) else None


def expected_certs(path):
    if not os.path.exists(path):
        fail(f"{path} is missing: the maintainer's release certificate (docs/release-process.md step 1) is not set")
    certs = set()
    for line in open(path, encoding="utf-8"):
        line = line.split("#", 1)[0].strip()
        if line:
            cert = normalise(line.split()[-1])
            if cert is None:
                fail(f"{path}: {line!r} is not a SHA-256")
            certs.add(cert)
    if not certs:
        fail(f"{path} lists no certificate")
    return certs


def main():
    if len(sys.argv) != 5:
        fail(__doc__.strip().splitlines()[2].strip())
    apk, tag, certs_file, out_dir = sys.argv[1:]
    code = version_code(tag)
    version = tag[1:]

    signed = subprocess.run([tool("apksigner"), "verify", "--print-certs", apk], capture_output=True, text=True)
    if signed.returncode != 0:
        fail(f"apksigner does not verify {apk}: {signed.stderr.strip() or signed.stdout.strip()}")
    found = {normalise(m) for m in re.findall(r"certificate SHA-256 digest: ([0-9a-fA-F:]+)", signed.stdout)}
    found.discard(None)
    expected = expected_certs(certs_file)
    if not found or found != expected:
        fail(f"signed by {sorted(found)}, expected {sorted(expected)}")

    badging = subprocess.run([tool("aapt2"), "dump", "badging", apk], capture_output=True, text=True)
    m = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging.stdout)
    if not m:
        fail(f"aapt2 cannot read the package line of {apk}")
    if m.group(1) != PACKAGE:
        fail(f"package is {m.group(1)}, not {PACKAGE}")
    if int(m.group(2)) != code or m.group(3) != version:
        fail(f"APK is {m.group(3)} ({m.group(2)}), the tag {tag} needs {version} ({code})")

    os.makedirs(out_dir, exist_ok=True)
    name = f"OrbisLinkTV-{version}.apk"
    target = os.path.join(out_dir, name)
    shutil.copyfile(apk, target)
    digest = hashlib.sha256(open(target, "rb").read()).hexdigest()
    with open(target + ".sha256", "w", encoding="utf-8") as f:
        f.write(f"{digest}  {name}\n")
    manifest = {
        "schema": 1,
        "packageName": PACKAGE,
        "versionName": version,
        "versionCode": code,
        "apk": {"name": name, "size": os.path.getsize(target), "sha256": digest},
        "signingCertSha256": sorted(expected),
    }
    with open(os.path.join(out_dir, "update-manifest.json"), "w", encoding="utf-8") as f:
        json.dump(manifest, f, indent=2)
        f.write("\n")
    print(f"{name}: {digest}, {code}, signed by {', '.join(sorted(expected))}")


if __name__ == "__main__":
    main()
