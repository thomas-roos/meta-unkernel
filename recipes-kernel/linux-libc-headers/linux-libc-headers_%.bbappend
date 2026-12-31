# The guest's kernel has arm64's ABI; only a long is shorter in WebAssembly.
do_install:append:wasm32() {
    printf '%s\n' '#define __BITS_PER_LONG 32' '#include <asm-generic/bitsperlong.h>' > ${D}${includedir}/asm/bitsperlong.h
}
