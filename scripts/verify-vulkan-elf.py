#!/usr/bin/env python3
"""Check the exact packaged Vulkan ELF files, including version-needs metadata."""
import hashlib
import pathlib
import re
import subprocess
import sys
import tempfile
import zipfile

apk = pathlib.Path(sys.argv[1])
vendor = pathlib.Path(sys.argv[2])
prefix = "lib/arm64-v8a/"
runtime = "libexecutorch_jni.so"
backend = "libvulkan_executorch_backend.so"
names = (runtime, backend, "libreverb_jni.so", "libreverb_preloader.so")
platform = set("libc.so libm.so libdl.so liblog.so libz.so libandroid.so libvulkan.so libnativewindow.so libsync.so libjnigraphics.so libEGL.so libGLESv2.so libGLESv3.so libmediandk.so libaaudio.so libOpenSLES.so".split())

def readelf(flag, path):
    return subprocess.check_output(["readelf", "--wide", flag, str(path)], text=True)

def sha(data):
    return hashlib.sha256(data).hexdigest()

with zipfile.ZipFile(apk) as z, tempfile.TemporaryDirectory() as tmp:
    libs = {n[len(prefix):] for n in z.namelist() if n.startswith(prefix) and n.endswith(".so")}
    assert "libexecutorch.so" in libs, "Missing CPU runtime"
    assert "libexecutorch_vulkan_runtime.so" not in libs, "Stale modified ELF"
    assert not any("qnn" in n.lower() for n in libs), "Unexpected QNN library"
    for filename, original in ((runtime, "libexecutorch.so"), (backend, backend)):
        a, b = z.read(prefix + filename), (vendor / original).read_bytes()
        assert a == b, f"{filename}: vendor bytes changed, APK={sha(a)}, source={sha(b)}"
        print(f"{filename}: original vendor SHA-256 {sha(a)}")
    for filename in names:
        f = pathlib.Path(tmp) / filename
        f.write_bytes(z.read(prefix + filename))
        d = readelf("-d", f)
        needed = set(re.findall(r"\(NEEDED\).*?\[(.*?)\]", d))
        sonames = re.findall(r"\(SONAME\).*?\[(.*?)\]", d)
        version = readelf("-V", f)
        files = set(re.findall(r"\bFile:\s+(\S+)\s+Cnt:", version))
        assert files <= needed, f"{filename}: invalid VERNEED entries {files - needed}"
        assert needed <= libs | platform, f"{filename}: missing libraries {needed - libs - platform}"
        assert sonames == [filename], f"{filename}: invalid SONAME {sonames}"
        assert "libexecutorch.so" not in needed, f"{filename}: depends on CPU filename"
        if filename == "libreverb_jni.so":
            assert runtime in needed, f"{filename}: no Vulkan runtime reference"
        print(f"{filename}: SONAME, NEEDED and VERNEED valid: {sorted(needed)}")
print("Packaged Vulkan ELF checks passed (not an Android runtime test).")
