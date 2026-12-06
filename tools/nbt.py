"""Minimal NBT reader/writer (gzip structure files), enough for Ponder schematics.

Values: dict = compound, list = list (element type inferred), int/str/float as tagged by the helpers below.
Use Int(), Byte(), Short(), Long(), Float(), Double() wrappers when the exact type matters; plain int = TAG_Int,
plain float = TAG_Double, str = TAG_String, bool = TAG_Byte.
"""
import gzip
import io
import struct


class _Num:
    def __init__(self, v): self.v = v
    def __repr__(self): return f"{type(self).__name__}({self.v})"
    def __eq__(self, o): return type(o) is type(self) and o.v == self.v


class Byte(_Num): pass
class Short(_Num): pass
class Int(_Num): pass
class Long(_Num): pass
class Float(_Num): pass
class Double(_Num): pass
class IntArray(_Num): pass
class LongArray(_Num): pass
class ByteArray(_Num): pass


def _tag_of(v):
    if isinstance(v, bool): return 1
    if isinstance(v, Byte): return 1
    if isinstance(v, Short): return 2
    if isinstance(v, (Int, int)): return 3
    if isinstance(v, Long): return 4
    if isinstance(v, Float): return 5
    if isinstance(v, (Double, float)): return 6
    if isinstance(v, ByteArray): return 7
    if isinstance(v, str): return 8
    if isinstance(v, list): return 9
    if isinstance(v, dict): return 10
    if isinstance(v, IntArray): return 11
    if isinstance(v, LongArray): return 12
    raise TypeError(type(v))


def _w(out, tag, v):
    raw = v.v if isinstance(v, _Num) else v
    if tag == 1: out.write(struct.pack(">b", int(raw)))
    elif tag == 2: out.write(struct.pack(">h", raw))
    elif tag == 3: out.write(struct.pack(">i", raw))
    elif tag == 4: out.write(struct.pack(">q", raw))
    elif tag == 5: out.write(struct.pack(">f", raw))
    elif tag == 6: out.write(struct.pack(">d", raw))
    elif tag == 7: out.write(struct.pack(">i", len(raw)) + bytes(raw))
    elif tag == 8:
        b = raw.encode("utf-8")
        out.write(struct.pack(">H", len(b)) + b)
    elif tag == 9:
        et = _tag_of(raw[0]) if raw else 0
        out.write(struct.pack(">bi", et, len(raw)))
        for e in raw: _w(out, et, e)
    elif tag == 10:
        for k, e in raw.items():
            t = _tag_of(e)
            out.write(struct.pack(">b", t))
            _w(out, 8, k)
            _w(out, t, e)
        out.write(b"\x00")
    elif tag == 11: out.write(struct.pack(">i", len(raw)) + b"".join(struct.pack(">i", x) for x in raw))
    elif tag == 12: out.write(struct.pack(">i", len(raw)) + b"".join(struct.pack(">q", x) for x in raw))


def _r(inp, tag):
    def take(fmt):
        n = struct.calcsize(fmt)
        return struct.unpack(fmt, inp.read(n))[0]
    if tag == 1: return Byte(take(">b"))
    if tag == 2: return Short(take(">h"))
    if tag == 3: return take(">i")
    if tag == 4: return Long(take(">q"))
    if tag == 5: return Float(take(">f"))
    if tag == 6: return take(">d")
    if tag == 7: return ByteArray(list(inp.read(take(">i"))))
    if tag == 8: return inp.read(take(">H")).decode("utf-8")
    if tag == 9:
        et, n = take(">b"), take(">i")
        return [_r(inp, et) for _ in range(n)]
    if tag == 10:
        d = {}
        while True:
            t = take(">b")
            if t == 0: return d
            k = _r(inp, 8)
            d[k] = _r(inp, t)
    if tag == 11: return IntArray([take(">i") for _ in range(take(">i"))])
    if tag == 12: return LongArray([take(">q") for _ in range(take(">i"))])
    raise ValueError(tag)


def write(path, root):
    buf = io.BytesIO()
    buf.write(b"\x0a")
    _w(buf, 8, "")
    _w(buf, 10, root)
    with gzip.open(path, "wb") as f:
        f.write(buf.getvalue())


def read_bytes(data):
    inp = io.BytesIO(gzip.decompress(data))
    assert inp.read(1) == b"\x0a"
    _r(inp, 8)
    return _r(inp, 10)
