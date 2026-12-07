"""Minimal reader/writer for Minecraft 1.12 (Anvil, numeric block id) region files, as exported by WorldPainter.

Chunk layout: Level.Sections[] each with Y, Blocks (4096 bytes, index y*256 + z*16 + x), Data (2048 nibbles),
optional Add; Level.HeightMap (256 ints).
"""
import io
import struct
import zlib
import numpy as np
import nbtlib


class Region:
    def __init__(self, path):
        self.path = path
        self.raw = open(path, 'rb').read()
        self.chunks = {}          # (cx, cz) local -> nbtlib.File
        for i in range(1024):
            off = struct.unpack('>I', self.raw[i * 4:i * 4 + 4])[0]
            sec = off >> 8
            if not sec:
                continue
            ln = struct.unpack('>I', self.raw[sec * 4096:sec * 4096 + 4])[0]
            comp = self.raw[sec * 4096 + 4]
            data = self.raw[sec * 4096 + 5:sec * 4096 + 4 + ln]
            data = zlib.decompress(data) if comp == 2 else data
            self.chunks[(i % 32, i // 32)] = nbtlib.File.parse(io.BytesIO(data))

    # --- block arrays per chunk: ids[y, z, x], data[y, z, x] over the full 256 height ----------------
    @staticmethod
    def chunk_arrays(t):
        lvl = t['Level']
        ids = np.zeros((256, 16, 16), np.uint8)
        dat = np.zeros((256, 16, 16), np.uint8)
        for s in lvl['Sections']:
            y = int(s['Y'])
            b = np.frombuffer(np.asarray(s['Blocks'], dtype=np.int8).tobytes(), np.uint8).reshape(16, 16, 16)
            d = np.frombuffer(np.asarray(s['Data'], dtype=np.int8).tobytes(), np.uint8)
            nib = np.empty(4096, np.uint8)
            nib[0::2] = d & 15
            nib[1::2] = d >> 4
            ids[y * 16:y * 16 + 16] = b
            dat[y * 16:y * 16 + 16] = nib.reshape(16, 16, 16)
        return ids, dat

    def surface(self):
        """-> (ids, data, height) 512x512 arrays [z, x] of the top non-air block in each column."""
        sid = np.zeros((512, 512), np.uint8)
        sda = np.zeros((512, 512), np.uint8)
        sh = np.zeros((512, 512), np.int16)
        for (cx, cz), t in self.chunks.items():
            ids, dat = self.chunk_arrays(t)
            solid = ids != 0
            top = 255 - np.argmax(solid[::-1], axis=0)          # [z, x]
            top[~solid.any(axis=0)] = 0
            zz, xx = np.indices((16, 16))
            sid[cz * 16:cz * 16 + 16, cx * 16:cx * 16 + 16] = ids[top, zz, xx]
            sda[cz * 16:cz * 16 + 16, cx * 16:cx * 16 + 16] = dat[top, zz, xx]
            sh[cz * 16:cz * 16 + 16, cx * 16:cx * 16 + 16] = top
        return sid, sda, sh
