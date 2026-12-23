"""Reject known local credentials in Git and uncompressed release APK entries."""
import os
import pathlib
import re
import subprocess
import sys
import zipfile

ROOT = pathlib.Path(__file__).resolve().parents[1]


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT)


def main():
    os.chdir(ROOT)
    properties = ROOT / "local.properties"
    values = dict(line.split("=", 1) for line in
                  (properties.read_text(encoding="utf-8-sig").splitlines() if properties.exists() else [])
                  if "=" in line and not line.startswith("#"))
    secrets = set()
    for name, env in [("tianditu.tk", "TIANDITU_TK"), ("amap.web.key", "AMAP_WEB_KEY"),
                      ("release.storePassword", "BIKE_KEYSTORE_PASSWORD"),
                      ("release.keyPassword", "BIKE_KEY_PASSWORD")]:
        for value in [values.get(name, ""), os.getenv(env, "")]:
            if value.strip():
                secrets.update(value.strip().encode(enc) for enc in ("utf-8", "utf-16-le"))

    def check(data, source):
        if any(value in data for value in secrets):
            raise SystemExit("Blocked: local secret found in " + source)
        if re.search(rb"-----BEGIN (?:RSA |EC |ENCRYPTED )?PRIVATE KEY-----|gh[pousr]_[a-zA-Z0-9]{30,}", data):
            raise SystemExit("Blocked: possible private key or token in " + source)

    objects = {row.split(b" ", 1)[0] for row in git("rev-list", "--objects", "--all").splitlines()}
    for entry in git("ls-files", "--stage", "-z").split(b"\0"):
        if not entry:
            continue
        meta, path = entry.split(b"\t", 1)
        if path.lower().endswith((b"local.properties", b".p12", b".keystore", b".jks", b".pfx", b".dpapi", b".apk")):
            raise SystemExit("Blocked: private file type staged")
        objects.add(meta.split()[1])
    with subprocess.Popen(["git", "cat-file", "--batch"], stdin=subprocess.PIPE, stdout=subprocess.PIPE) as proc:
        try:
            for obj in objects:
                proc.stdin.write(obj + b"\n")
                proc.stdin.flush()
                size = int(proc.stdout.readline().split()[2])
                check(proc.stdout.read(size), "Git object " + obj.decode())
                proc.stdout.read(1)
        finally:
            proc.stdin.close()
    if proc.returncode:
        raise SystemExit("Git scan failed")
    print("Git history and index checked:", len(objects), "objects")
    apk = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "app/build/outputs/apk/release/app-release.apk")
    with zipfile.ZipFile(apk) as archive:
        for entry in archive.infolist():
            data = archive.read(entry)
            check(data, "APK entry " + entry.filename)
            if entry.filename.endswith(".dex"):
                for marker in ("收到定位 ", "偏航重算：从", "BikeImport", "DebugTransferProvider"):
                    if marker.encode() in data:
                        raise SystemExit("Blocked: development diagnostics or provider in release")
    print("Checked", apk.name, "for known secrets and debug diagnostics")
    if not secrets:
        print("Warning: no local secrets supplied for exact comparison")


if __name__ == "__main__":
    main()
