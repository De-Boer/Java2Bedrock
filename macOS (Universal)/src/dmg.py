#!/usr/bin/env python3
"""Compresses a raw disk image into a .dmg (the UDZO format macOS uses): python3 dmg.py input.iso output.dmg

Only needed when the macOS app is built on Linux; on a Mac, build.sh uses Apple's own hdiutil.
"""
import plistlib
import struct
import sys
import uuid
import zlib

SECTOR = 512
CHUNK = 2048 * SECTOR
ZLIB, END = 0x80000005, 0xFFFFFFFF


def checksum(value):
    """A CRC32 in the layout the format uses: type, size in bits, 32 words of which the first is used."""
    return struct.pack(">III", 2, 32, value) + bytes(124)


def convert(source, target):
    chunks = []
    sector = offset = plain_crc = data_crc = 0
    with open(source, "rb") as raw, open(target, "wb") as out:
        while block := raw.read(CHUNK):
            block += bytes(-len(block) % SECTOR)
            packed = zlib.compress(block, 9)
            chunks.append(struct.pack(">IIQQQQ", ZLIB, 0, sector, len(block) // SECTOR, offset, len(packed)))
            out.write(packed)
            plain_crc = zlib.crc32(block, plain_crc)
            data_crc = zlib.crc32(packed, data_crc)
            sector += len(block) // SECTOR
            offset += len(packed)
        chunks.append(struct.pack(">IIQQQQ", END, 0, sector, 0, offset, 0))

        table = (b"mish" + struct.pack(">IQQQII", 1, 0, sector, 0, CHUNK // SECTOR + 8, 0) + bytes(24)
                 + checksum(plain_crc) + struct.pack(">I", len(chunks)) + b"".join(chunks))
        name = "whole disk (Apple_ISO : 0)"
        xml = plistlib.dumps({"resource-fork": {"blkx": [
            {"Attributes": "0x0050", "CFName": name, "Data": table, "ID": "0", "Name": name}]}})
        out.write(xml)

        master_crc = zlib.crc32(struct.pack(">I", plain_crc))
        out.write(b"koly" + struct.pack(">IIIQQQQQII", 4, 512, 1, 0, 0, offset, 0, 0, 1, 1) + uuid.uuid4().bytes
                  + checksum(data_crc) + struct.pack(">QQ", offset, len(xml)) + bytes(120)
                  + checksum(master_crc) + struct.pack(">IQ", 1, sector) + bytes(12))


if __name__ == "__main__":
    convert(sys.argv[1], sys.argv[2])
