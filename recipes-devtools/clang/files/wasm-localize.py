#!/usr/bin/env python3
"""wasm-localize.py OBJECT: makes the hidden symbols of a library in one object file local to it.
wasm-localize.py --before FILE COPY: prepares an object file or archive for the link into one, see TLS.
wasm-localize.py --names PROGRAM: corrects the number of functions with a name, see names().

A shared library in ELF keeps its hidden symbols to itself. Here a library is linked
into the program like a static one, where two libraries with a hidden function of the same
name would get one of the two. Changes files in place, no size changes.
"""
import sys

WEAK, LOCAL, HIDDEN, UNDEFINED, EXPLICIT = 1, 2, 4, 0x10, 0x40

# A thread's variable of another library: wasm-ld refuses R_WASM_MEMORY_ADDR_TLS_SLEB for it with -r too, though it
# only has to pass that on (scanRelocations() in lld/wasm/Relocations.cpp). So it gets to see
# R_WASM_MEMORY_ADDR_REL_SLEB, which has the same form and which only position-independent code has.
TLS, OTHER = 21, 11
# The types of relocations with an addend.
ADDEND = {3, 4, 5, 8, 9, 11, 14, 15, 16, 17, 21, 22, 23, 25}


class Reader:
    def __init__(self, b, i, end):
        self.b, self.i, self.end = b, i, end

    def u(self):
        r = s = 0
        while True:
            c = self.b[self.i]
            self.i += 1
            r |= (c & 127) << s
            s += 7
            if c < 128:
                return r

    def part(self):
        n = self.u()
        self.i += n
        return Reader(self.b, self.i - n, self.i)

    def left(self):
        return self.i < self.end


def retype(b, start, end, old, new):
    """Changes the type of relocations in the object file that is there in b."""
    r = Reader(b, start + 8, end)
    while r.left():
        kind = r.u()
        s = r.part()
        if kind != 0:
            continue
        name = s.part()
        if not b[name.i:name.end].startswith(b"reloc."):
            continue
        s.u()
        for _ in range(s.u()):
            at = s.i
            what = s.u()
            if what == old:
                b[at] = new
            elif what == new:
                sys.exit("wasm-localize: this is position-independent code")
            s.u(), s.u()
            if what in ADDEND:
                s.u()


def before(source, target):
    with open(source, "rb") as f:
        b = bytearray(f.read())
    if b[:8] == b"!<arch>\n":
        i = 8
        while i + 60 <= len(b):
            n = int(b[i + 48:i + 58])
            if b[i + 60:i + 64] == b"\0asm":
                retype(b, i + 60, i + 60 + n, TLS, OTHER)
            i += 60 + n + n % 2
    else:
        retype(b, 0, len(b), TLS, OTHER)
    with open(target, "wb") as f:
        f.write(b)


def names(path):
    """wasm-ld counts functions that have a name for debugging only (numNamedFunctions() in
    lld/wasm/SyntheticSections.cpp), but does not write them: Binaryen reads past the end then."""
    with open(path, "rb") as f:
        b = bytearray(f.read())
    r = Reader(b, 8, len(b))
    while r.left():
        kind = r.u()
        s = r.part()
        if kind != 0:
            continue
        name = s.part()
        if b[name.i:name.end] != b"name":
            continue
        while s.left():
            sub = s.u()
            t = s.part()
            if sub != 1:
                continue
            at = t.i
            t.u()
            first, n = t.i, 0
            while t.left():
                t.u()
                t.part()
                n += 1
            # As many bytes as before, which LEB128 allows.
            for i in range(at, first):
                b[i] = n & 127 | (128 if i + 1 < first else 0)
                n >>= 7
    with open(path, "wb") as f:
        f.write(b)


def main():
    if sys.argv[1] == "--names":
        names(sys.argv[2])
        return
    if sys.argv[1] == "--before":
        before(*sys.argv[2:])
        return
    path = sys.argv[1]
    with open(path, "rb") as f:
        b = bytearray(f.read())
    r = Reader(b, 8, len(b))
    symbols, comdat = [], set()
    while r.left():
        kind = r.u()
        s = r.part()
        if kind != 0:
            continue
        name = s.part()
        if b[name.i:name.end] != b"linking":
            continue
        s.u()
        while s.left():
            sub = s.u()
            t = s.part()
            if sub == 7:
                # What may be in several object files, of which the linker takes one: stays as it is.
                for _ in range(t.u()):
                    t.part()
                    t.u()
                    comdat.update([(t.u(), t.u()) for _ in range(t.u())])
            elif sub == 8:
                for _ in range(t.u()):
                    what = t.u()
                    at = t.i
                    flags = t.u()
                    index = None
                    if what in (0, 2, 4, 5):
                        index = t.u()
                        if not flags & UNDEFINED or flags & EXPLICIT:
                            t.part()
                    elif what == 1:
                        t.part()
                        if not flags & UNDEFINED:
                            index = t.u()
                            t.u(), t.u()
                    else:
                        t.u()
                    if flags & HIDDEN and not flags & UNDEFINED:
                        symbols.append((at, {0: 1, 1: 0}.get(what), index))
    for at, kind, index in symbols:
        if (kind, index) not in comdat:
            b[at] = b[at] & ~WEAK | LOCAL
    if "--after" in sys.argv:
        retype(b, 0, len(b), OTHER, TLS)
    with open(path, "wb") as f:
        f.write(b)


if __name__ == "__main__":
    main()
