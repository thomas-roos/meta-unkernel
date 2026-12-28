# The guest's kernel has arm64's ABI; only a long is shorter in WebAssembly.
do_install:append:wasm32() {
    # musl's 64 bit time would select the kernel's short struct input_event.
    sed -i 's/^#if (__BITS_PER_LONG != 32 || !defined(__USE_TIME_BITS64)) && !defined(__KERNEL__)$/#if 1/' ${D}${includedir}/linux/input.h
    grep -q '^#if 1$' ${D}${includedir}/linux/input.h || bbfatal "linux/input.h changed: check struct input_event"
    printf '%s\n' '#define __BITS_PER_LONG 32' '#include <asm-generic/bitsperlong.h>' > ${D}${includedir}/asm/bitsperlong.h
}
