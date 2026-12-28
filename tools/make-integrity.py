#!/usr/bin/env python3
"""Beta 1.0 anti-modification: sign a hash manifest of every APK entry.

Usage: make-integrity.py <unsigned.apk> <keystore>
Hashes all entries except META-INF/* and assets/integrity.bin itself,
signs the manifest (SHA256withRSA) with the original signing key, and
injects assets/integrity.bin = BE32 manifest_len | manifest | signature
into the APK (before zipalign + apksigner in package-apk.sh).
Integrity.java verifies cert + signature + every entry at startup.
"""
import hashlib
import os
import struct
import subprocess
import sys
import tempfile
import zipfile

ENTRY = "assets/integrity.bin"


def main() -> int:
    apk, keystore = sys.argv[1], sys.argv[2]
    with zipfile.ZipFile(apk) as z:
        lines = []
        for info in z.infolist():
            name = info.filename
            if name.endswith("/") or name == ENTRY or name.startswith("META-INF/"):
                continue
            digest = hashlib.sha256(z.read(name)).hexdigest()
            lines.append(f"{digest} {name}")
    lines.sort(key=lambda line: line.split(" ", 1)[1])
    manifest = ("\n".join(lines) + "\n").encode()

    with tempfile.TemporaryDirectory() as tmp:
        p12 = os.path.join(tmp, "key.p12")
        key_pem = os.path.join(tmp, "key.pem")
        manifest_path = os.path.join(tmp, "manifest.txt")
        sig_path = os.path.join(tmp, "manifest.sig")
        keytool = os.path.expanduser("~/workspace/toolchains/jdk/bin/keytool")
        subprocess.run(
            [keytool, "-importkeystore", "-srckeystore", keystore,
             "-srcstorepass", "android", "-destkeystore", p12,
             "-deststoretype", "PKCS12", "-deststorepass", "android", "-noprompt"],
            check=True, capture_output=True)
        subprocess.run(
            ["openssl", "pkcs12", "-in", p12, "-passin", "pass:android",
             "-nocerts", "-nodes", "-out", key_pem],
            check=True, capture_output=True)
        with open(manifest_path, "wb") as f:
            f.write(manifest)
        subprocess.run(
            ["openssl", "dgst", "-sha256", "-sign", key_pem,
             "-out", sig_path, manifest_path],
            check=True, capture_output=True)
        with open(sig_path, "rb") as f:
            signature = f.read()

    blob = struct.pack(">I", len(manifest)) + manifest + signature
    with zipfile.ZipFile(apk, "a", zipfile.ZIP_DEFLATED) as z:
        z.writestr(ENTRY, blob)
    print(f"integrity: {len(lines)} entries signed, manifest {len(manifest)} bytes")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
