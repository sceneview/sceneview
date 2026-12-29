#!/usr/bin/env python3
"""Does a minified APK still hold every Filament class that Filament's native code finds by name?

    check-native-names.py <apk>

FindClass() takes a name, so the class must be in the app under that very name. The names are read
from the .so files of the APK, which makes this check follow a Filament upgrade on its own. When it
fails, add what the native code looks up to sceneview/consumer-rules.pro, members included.
"""
import re
import struct
import sys
import zipfile


def dex_classes(dex):
    """The classes a dex file defines, as com/example/Name."""
    strings, types, classes = (struct.unpack_from("<I", dex, at)[0] for at in (60, 68, 100))
    count = struct.unpack_from("<I", dex, 96)[0]
    for i in range(count):
        type_id = struct.unpack_from("<I", dex, classes + 32 * i)[0]
        string_id = struct.unpack_from("<I", dex, types + 4 * type_id)[0]
        at = struct.unpack_from("<I", dex, strings + 4 * string_id)[0]
        while dex[at] & 0x80:  # The length, a ULEB128, comes first.
            at += 1
        yield dex[at + 1:dex.index(0, at + 1)].decode()[1:-1]


looked_up, defined = {}, set()
with zipfile.ZipFile(sys.argv[1]) as apk:
    for name in apk.namelist():
        if re.fullmatch(r"classes\d*\.dex", name):
            defined.update(dex_classes(apk.read(name)))
        elif name.endswith(".so"):
            for found in re.findall(rb"com/google/android/filament/[\w/$]+", apk.read(name)):
                looked_up.setdefault(found.decode(), name)

missing = sorted(set(looked_up) - defined)
for name in missing:
    print(f"::error::{looked_up[name]} looks up {name}, which R8 removed or renamed")
print(f"{len(looked_up) - len(missing)} of the {len(looked_up)} Filament classes that native code names are in the app")
sys.exit(bool(missing) or not looked_up)
