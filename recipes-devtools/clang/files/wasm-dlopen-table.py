#!/usr/bin/env python3
"""wasm-dlopen-table.py NAME=ARCHIVE...: a table of what the libraries export, for dlopen() and dlsym().

Writes assembly for clang to standard output. An address of a function in
WebAssembly needs its type, so this reads the symbols and types of the object
files in each library. See src/ldso/wasm32/dlopen.c of musl's wasm32 port.
"""
import sys

TYPES = {0x7F: "i32", 0x7E: "i64", 0x7D: "f32", 0x7C: "f64", 0x7B: "v128", 0x70: "funcref", 0x6F: "externref"}
WEAK, LOCAL, HIDDEN, UNDEFINED, EXPLICIT = 1, 2, 4, 0x10, 0x40


class Reader:
    def __init__(self, b, i=0):
        self.b, self.i = b, i

    def u(self):
        r = s = 0
        while True:
            c = self.b[self.i]
            self.i += 1
            r |= (c & 127) << s
            s += 7
            if c < 128:
                return r

    def bytes(self):
        n = self.u()
        self.i += n
        return self.b[self.i - n:self.i]

    def limits(self):
        flags = self.u()
        self.u()
        if flags & 1:
            self.u()


def members(b):
    """The object files in an archive."""
    if b[:8] != b"!<arch>\n":
        yield b
        return
    i = 8
    while i + 60 <= len(b):
        n = int(b[i + 48:i + 58])
        name = b[i:i + 16].rstrip()
        data = b[i + 60:i + 60 + n]
        i += 60 + n + n % 2
        if name.startswith(b"#1/"):
            data = data[int(name[3:]):]
        if data[:4] == b"\0asm":
            yield data


def exported(b):
    """(name, a function's type or None for data) of each symbol that others may use."""
    types, functions, imports = [], [], []
    r = Reader(b, 8)
    while r.i < len(b):
        kind = b[r.i]
        r.i += 1
        s = Reader(r.bytes())
        if kind == 1:
            for _ in range(s.u()):
                form = s.b[s.i]
                s.i += 1
                if form != 0x60:
                    sys.exit(f"wasm-dlopen-table: a type of form {form:#x}")
                types.append([[TYPES[s.u()] for _ in range(s.u())] for _ in range(2)])
        elif kind == 2:
            for _ in range(s.u()):
                s.bytes()
                name, what = s.bytes(), s.u()
                if what == 0:
                    imports.append(name)
                    functions.append(s.u())
                elif what == 1:
                    s.u()
                    s.limits()
                elif what == 2:
                    s.limits()
                else:
                    s.i += 2  # a global: type, mutable; a tag: attribute, type
        elif kind == 3:
            functions += [s.u() for _ in range(s.u())]
        elif kind == 0 and s.bytes() == b"linking":
            s.u()
            while s.i < len(s.b):
                sub = s.b[s.i]
                s.i += 1
                t = Reader(s.bytes())
                if sub != 8:
                    continue
                for _ in range(t.u()):
                    what = t.b[t.i]
                    t.i += 1
                    flags = t.u()
                    index = name = None
                    if what in (0, 2, 4, 5):
                        index = t.u()
                        if not flags & UNDEFINED or flags & EXPLICIT:
                            name = t.bytes()
                    elif what == 1:
                        name = t.bytes()
                        if not flags & UNDEFINED:
                            t.u(), t.u(), t.u()
                    else:
                        t.u()
                    if name and what in (0, 1) and not flags & (LOCAL | HIDDEN | UNDEFINED):
                        yield name.decode(), types[functions[index]] if what == 0 else None


def main():
    out, tables, seen = [], [], set()
    for number, arg in enumerate(sys.argv[1:]):
        lib, path = arg.split("=", 1)
        with open(path, "rb") as f:
            data = f.read()
        found = {}
        for member in members(data):
            for name, kind in exported(member):
                found.setdefault(name, kind)
        if not found:
            sys.exit(f"wasm-dlopen-table: {path} exports nothing")
        # As strcmp() has them.
        names = sorted(found, key=str.encode)
        rows, offset = [], 0
        for name in names:
            if found[name] and name not in seen:
                out.append(f'\t.functype {name} ({", ".join(found[name][0])}) -> ({", ".join(found[name][1])})')
            seen.add(name)
            rows.append(f'\t.int32 .Ls{number}+{offset}\n\t.int32 {name}')
            offset += len(name.encode()) + 1
        strings = "".join(f'\t.asciz "{name}"\n' for name in names)
        out.append(f'\t.section .rodata.dl.s{number},"",@\n.Ls{number}:\n{strings}\t.size .Ls{number}, {offset}')
        out.append(f'\t.section .data.rel.ro.dl.t{number},"",@\n\t.p2align 2\n.Lt{number}:\n' + "\n".join(rows) + f"\n\t.size .Lt{number}, {8 * len(names)}")
        out.append(f'\t.section .rodata.dl.n{number},"",@\n.Ln{number}:\n\t.asciz "{lib}"\n\t.size .Ln{number}, {len(lib) + 1}')
        tables.append(f"\t.int32 .Ln{number}\n\t.int32 {len(names)}\n\t.int32 .Lt{number}")
    size = 12 * len(tables) + 12
    out.append('\t.section .data.rel.ro.dl,"",@\n\t.p2align 2\n\t.globl __wasm_dl_libraries\n__wasm_dl_libraries:\n' + "\n".join(tables) + f"\n\t.int32 0\n\t.int32 0\n\t.int32 0\n\t.size __wasm_dl_libraries, {size}")
    print("\n".join(out))


if __name__ == "__main__":
    main()
