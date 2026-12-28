# Compiles a Linux program to WebAssembly, for a guest of unkernel: with zig's
# clang and musl-wasm. For a recipe or bbappend: put WASM_CC, WASM_CFLAGS and
# WASM_LDFLAGS where the build wants them, then run wasm_finish on the program.

WASM_DEPENDS = "zig-bin-native binaryen-bin-native musl-wasm"
WASM_SYSROOT = "${STAGING_LIBDIR}/musl-wasm"

WASM_CC = "zig cc -target wasm32-freestanding -nostdinc -isystem ${WASM_SYSROOT}/include"
# An undeclared function would become a call with the wrong signature: a trap.
WASM_CFLAGS = "-mbulk-memory -D__linux__ -D__unix__ -Dlinux \
               -Werror=implicit-function-declaration"
WASM_LDFLAGS = "${WASM_SYSROOT}/lib/libc.a -Wl,--entry,_start -Wl,-z,stack-size=1048576"

# wasm_finish <program>...: gives it fork() and setjmp() (Asyncify), and optimises.
wasm_finish() {
    for f in "$@"; do
        wasm-opt $f --strip-debug --enable-bulk-memory --enable-sign-ext --enable-mutable-globals \
            --enable-nontrapping-float-to-int --enable-multivalue --enable-reference-types \
            --asyncify -O2 -o $f.opt
        chmod 0755 $f.opt
        mv $f.opt $f
    done
}
