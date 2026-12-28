# SPDX-License-Identifier: MIT
"""Which functions of a program of musl-wasm can be below a fork() or setjmp().

Reads the module as text (wasm-opt -S) and prints their names, for
wasm-opt --pass-arg=asyncify-onlylist@@FILE: Asyncify makes code two to three
times slower, and would take every function that calls through a pointer.
Here such a call reaches the functions of its type only. The module needs its
names.

Taken for granted: signal handlers, and the callbacks of the functions in
NEVER, call neither fork() nor setjmp(). (longjmp() is no matter.) In a handler
the library notices, see setjmp.c.
"""
import collections
import re
import sys

# These call through pointers of common types, or are the bottom of the stack.
NEVER = re.compile(
    r"__wasm_drive|__wasm_catch|deliver|smoothsort|trinkle|sift|qsort.*|bsearch|"
    r"tre_.*|reg(comp|exec|error|free)|v?[sfda]?n?printf(_core)?|vf?w?printf|"
    r"__stdio_.*|__fwritex|__overflow|__uflow|__toread|__towrite|fflush.*|"
    r"fclose|fopen.*|fdopen|fread.*|fwrite.*|_?_?fseek.*|f?put[cs].*|f?get[cs].*|"
    r"getdelim|getline")
NAME = r'\$(?:"[^"]*"|[^\s()]+)'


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
        if f in found or NEVER.fullmatch(f[1:]):
            continue
        found.add(f)
        todo += callers[f]
        if f in pointed:
            todo += callers_by_type[functions[f]]
    for f in sorted(found):
        print(f[1:])


main(sys.stdin)
