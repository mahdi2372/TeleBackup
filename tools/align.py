#!/usr/bin/env python3
"""Minimal zipalign replacement: rewrites the APK so every uncompressed (STORED)
entry starts on a 4-byte boundary. Android 11+ needs resources.arsc stored and aligned."""
import struct
import sys
import zipfile

ALIGN = 4
EXTRA_ID = 0xD935  # same extra-field id real zipalign uses


def align(src, dst):
    zin = zipfile.ZipFile(src, "r")
    zout = zipfile.ZipFile(dst, "w")
    for info in zin.infolist():
        data = zin.read(info.filename)
        zi = zipfile.ZipInfo(info.filename, date_time=info.date_time)
        zi.compress_type = info.compress_type
        zi.external_attr = info.external_attr
        zi.create_system = 3
        if info.compress_type == zipfile.ZIP_STORED:
            name = info.filename.encode("utf-8")
            base = zout.fp.tell()
            pad = (ALIGN - (base + 30 + len(name)) % ALIGN) % ALIGN
            # 4 bytes extra header + payload; pad==0 -> keep 4-byte malformed? use 0
            zi.extra = struct.pack("<HH", EXTRA_ID, pad) + b"\x00" * pad if pad else b""
        zout.writestr(zi, data)
    zout.close()
    zin.close()


if __name__ == "__main__":
    align(sys.argv[1], sys.argv[2])
