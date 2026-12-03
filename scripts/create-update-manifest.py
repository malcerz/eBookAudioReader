#!/usr/bin/env python3
"""Generate the update manifest from the final signed APK, not Gradle guesses."""
import hashlib
import json
import pathlib
import re
import subprocess
import sys

apk = pathlib.Path(sys.argv[1])
tag = sys.argv[2]
aapt = sys.argv[3]
badging = subprocess.check_output([aapt, "dump", "badging", str(apk)], text=True)
m = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging, re.M)
if not m or m[1] != "pl.malcerz.ebookaudioreader":
    raise SystemExit("Unexpected APK package")
if not tag.startswith("v" + m[3] + "-build-"):
    raise SystemExit("Release tag does not match APK version")
digest = hashlib.sha256()
with apk.open("rb") as f:
    for block in iter(lambda: f.read(1024 * 1024), b""):
        digest.update(block)
data = dict(schema=1, packageName=m[1], versionCode=int(m[2]), versionName=m[3],
            size=apk.stat().st_size, sha256=digest.hexdigest(),
            url=f"https://github.com/malcerz/eBookAudioReader/releases/download/{tag}/{apk.name}")
pathlib.Path("update.json").write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")
print(json.dumps(data))
