# SPDX-License-Identifier: MIT
"""Which functions of a program of musl-wasm can be below a fork() or setjmp().

Reads the module as text (wasm-opt -S) and prints their names, for
wasm-opt --pass-arg=asyncify-onlylist@@FILE: Asyncify makes code two to three
times slower, and would take every function that calls through a pointer.
Here such a call reaches the functions of its type only. The module needs its
names.

Taken for granted: signal handlers, and what the C library's stdio and regular
expressions call, use neither fork() nor setjmp(). (longjmp() is no matter.) In
a handler the library notices, see setjmp.c. Not so for qsort(): gawk compiles
an expression, with setjmp(), in what it calls.
"""
import collections
import re
import sys

# The C library's that call through pointers of common types, and the bottom of the stack. Whole names:
# a program has its own, as less's getchr(), and one that is left out here wrongly breaks its stack.
NEVER = re.compile(
    r"__wasm_drive|__wasm_loop|__wasm_catch|deliver|"
    r"tre_.*|reg(comp|exec|error|free)|v?(s|sn|d|f)?printf|v?[fs]?wprintf|printf_core|wprintf_core|"
    r"__stdio_.*|__fwritex|__overflow|__uflow|__toread|__towrite|"
    r"fopen(cookie)?|fdopen|fclose|(__)?fseeko?(_unlocked)?|"
    r"(fflush|fread|fwrite|f?put[cs]|f?get[cs]|putchar|getchar)(_unlocked)?|getdelim|getline")
NAME = r'\$(?:"(?:\\.|[^"\\])*"|[^\s()]+)'


def plain(name):
    """The name as the module has it: the text quotes those of C++."""
    name = name[1:]
    return re.sub(r"\\(.)", r"\1", name[1:-1]) if name.startswith('"') else name


def signature(text):
    return tuple(tuple(t for g in re.findall(r"\(%s ([^()]*)\)" % kind, text)
                       for t in g.split() if not t.startswith("$"))
                 for kind in ("param", "result"))


def main(lines):
    types, functions, pointed = {}, {}, set()
    callers, callers_by_type = collections.defaultdict(set), collections.defaultdict(set)
    unwind = function = None
    for line in lines:
        if line.startswith(" (type "):
            types[re.search(NAME, line)[0]] = signature(line)
        elif line.startswith(' (import "asyncify" "start_unwind"'):
            unwind = re.search(r"\(func (%s)" % NAME, line)[1]
        elif line.startswith(" (elem "):
            pointed.update(re.findall(NAME, line))
        elif line.startswith(" (func "):
            function = re.search(NAME, line)[0]
            functions[function] = signature(line)
        elif function:
            for m in re.finditer(r"call (%s)" % NAME, line):
                callers[m[1]].add(function)
            for m in re.finditer(r"call_indirect [^(]*\(type (%s)\)" % NAME, line):
                callers_by_type[types[m[1]]].add(function)
    if functions and all(f[1:].isdigit() for f in functions):
        sys.exit("wasm-asyncify-list: the module has no names")
    found, todo = set(), list(callers[unwind])
    while todo:
        f = todo.pop()
        if f in found or NEVER.fullmatch(plain(f)):
            continue
        found.add(f)
        todo += callers[f]
        if f in pointed:
            todo += callers_by_type[functions[f]]
    for f in sorted(found):
        print(plain(f))


main(sys.stdin)
