FILESEXTRAPATHS:prepend:unkernel-tiny := "${THISDIR}/${BPN}:"

# Static: the image needs no C library or dynamic loader of its own.
SRC_URI:append:unkernel-tiny = " file://tiny.cfg"

# As WebAssembly, and nearly the same source and configuration.
FILESEXTRAPATHS:prepend:wasm32 := "${THISDIR}/${BPN}:"
SRC_URI:append:wasm32 = " \
    file://wasm.cfg \
    file://0001-ash-start-programs-with-posix_spawn-where-that-is-en.patch \
"
# For the boot disk that linux-unkernel makes.
SYSROOT_DIRS:append:wasm32 = " ${base_bindir} ${sysconfdir}"
