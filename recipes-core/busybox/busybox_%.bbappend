FILESEXTRAPATHS:prepend:unkernel-tiny := "${THISDIR}/${BPN}:"

# Static: the image needs no C library or dynamic loader of its own.
SRC_URI:append:unkernel-tiny = " file://tiny.cfg"

# DISTRO unkernel-wasm: as WebAssembly, and nearly the same source and configuration.
FILESEXTRAPATHS:prepend:unkernel-wasm := "${THISDIR}/${BPN}:"
SRC_URI:append:unkernel-wasm = " \
    file://wasm.cfg \
    file://0001-ash-start-programs-with-posix_spawn-where-that-is-en.patch \
"
