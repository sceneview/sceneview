#!/usr/bin/env python3
"""Does a minified APK still hold what Filament's native code finds by name?

    check-native-names.py <minified apk> <debug apk of the same app>

FindClass(), GetFieldID() and GetMethodID() take names, so the class, its fields and its methods must
be in the app under those very names. The names are read from the .so files, and the members that a
class has from the debug APK, so this check follows a Filament upgrade on its own. When it fails, add
what it names to sceneview/consumer-rules.pro.

It cannot see a class that native code reaches through an object instead of its name (MaterialProvider,
Scene$ForEachCallback, Stream$Builder, AutomationEngine), nor a constructor without parameters, whose name
and signature are in every library: .github/checks/minified.sh runs those.
"""
import re
import struct
import sys
import zipfile


def holds(code, name):
    """Is `name` a string of this library? One that ends a longer string counts, as linkers merge
    them, but not one that ends an exported symbol (Java_com_..._nGetMax)."""
    for found in re.finditer(re.escape(name.encode()) + rb"\0", code):
        start = code.rfind(b"\0", 0, found.start()) + 1
        if not code[start:found.start()].startswith((b"Java_", b"_Z")):
            return True
    return False


def dex_members(dex):
    """{class: {(name, JNI signature)}} for the Filament classes that a dex file defines."""
    u32 = lambda at: struct.unpack_from("<I", dex, at)[0]
    u16 = lambda at: struct.unpack_from("<H", dex, at)[0]

    def string(index):
        at = u32(u32(60) + 4 * index)
        while dex[at] & 0x80:  # The length, a ULEB128, comes first.
            at += 1
        return dex[at + 1:dex.index(0, at + 1)].decode(errors="replace")

    def signature(index):
        _, returns, parameters = struct.unpack_from("<III", dex, u32(76) + 12 * index)
        count = u32(parameters) if parameters else 0
        return f"({''.join(types[u16(parameters + 4 + 2 * i)] for i in range(count))}){types[returns]}"

    types = [string(u32(u32(68) + 4 * i)) for i in range(u32(64))]
    classes = {types[u32(u32(100) + 32 * i)][1:-1]: set() for i in range(u32(96))}
    classes = {name: members for name, members in classes.items() if name.startswith("com/google/android/filament/")}
    for count, table, is_method in ((u32(80), u32(84), False), (u32(88), u32(92), True)):
        for i in range(count):
            owner = types[u16(table + 8 * i)][1:-1]
            if owner in classes:
                index = u16(table + 8 * i + 2)
                described = signature(index) if is_method else types[index]
                classes[owner].add((string(u32(table + 8 * i + 4)), described))
    return classes


def read(path):
    classes, libraries = {}, {}
    with zipfile.ZipFile(path) as apk:
        for name in apk.namelist():
            if re.fullmatch(r"classes\d*\.dex", name):
                classes.update(dex_members(apk.read(name)))
            elif re.fullmatch(r"lib/arm64-v8a/.*\.so", name):
                libraries[name.rsplit("/", 1)[1]] = apk.read(name)
    return classes, libraries


minified, libraries = read(sys.argv[1])
original, _ = read(sys.argv[2])
looked_up, missing = set(), set()
for library, code in libraries.items():
    for name in {found.decode() for found in re.findall(rb"com/google/android/filament/[\w/$]+", code)}:
        looked_up.add(name)
        if name not in minified:
            missing.add(f"{library} looks up {name}, which R8 removed or renamed")
            continue
        # An enum read through values() needs no constant by its name.
        by_position = holds(code, f"()[L{name};")
        for member, described in original.get(name, set()) - minified[name]:
            if (member, described) == ("<init>", "()V") or by_position and described == f"L{name};":
                continue
            if holds(code, member) and holds(code, described):
                missing.add(f"{library} looks up {name}.{member} {described}, which R8 removed or renamed")

for line in sorted(missing):
    print(f"::error::{line}")
print(f"{len(looked_up)} Filament classes named by native code, {len(missing)} names missing")
sys.exit(bool(missing) or not looked_up)
