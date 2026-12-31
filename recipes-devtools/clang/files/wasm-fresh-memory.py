#!/usr/bin/env python3
"""wasm-fresh-memory.py FILE: no zeroing of the .bss when the program starts.

wasm-ld has a program with an imported memory do that, as it cannot know what the
memory holds. unkernel gives each program a new one, which is zero, and touching
all of it takes longer than the rest of the start. This sets the length of each
memory.fill in the start function (wasm-ld's __wasm_init_memory) to 0. Nothing
else is changed: a memset() of the program's own stays.
"""
import re
import sys


def leb(b, i):
    r = s = 0
    while True:
        c = b[i]
        i += 1
        r |= (c & 127) << s
        s += 7
        if c < 128:
            return r, i


def start_function(b):
    """The start function's body: where it begins and ends."""
    start = code = None
    i = 8
    imported = 0
    while i < len(b):
        kind, (size, i) = b[i], leb(b, i + 1)
        if kind == 2:
            n, j = leb(b, i)
            for _ in range(n):
                for _ in range(2):
                    size_, j = leb(b, j)
                    j += size_
                what = b[j]
                j += 1
                if what == 0:
                    imported += 1
                    _, j = leb(b, j)
                elif what in (1, 2):
                    j += what == 1  # the type of a table's elements
                    most, j = b[j] & 1, j + 1
                    for _ in range(1 + most):
                        _, j = leb(b, j)
                elif what == 3:
                    j += 2
                else:
                    _, j = leb(b, j + 1)
        elif kind == 8:
            start, _ = leb(b, i)
        elif kind == 10:
            code = i
        i += size
    if start is None or code is None:
        return 0, 0
    _, j = leb(b, code)
    for _ in range(start - imported):
        size, j = leb(b, j)
        j += size
    size, j = leb(b, j)
    return j, j + size


def fresh(b):
    """i32.const ADDRESS, i32.const 0, i32.const LENGTH, memory.fill"""
    at, end = start_function(b)
    fill = rb"(\x41[\x80-\xff]*[\x00-\x7f]\x41\x00\x41)([\x80-\xff]*[\x00-\x7f])(\xfc\x0b\x00)"
    return b[:at] + re.sub(fill, lambda m: m[1] + b"\x80" * (len(m[2]) - 1) + b"\x00" + m[3], b[at:end], flags=re.S) + b[end:]


if __name__ == "__main__":
    with open(sys.argv[1], "r+b") as f:
        was = f.read()
        f.seek(0)
        f.write(fresh(was))
