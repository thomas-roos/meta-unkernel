# The machines with tune-wasm32.inc: a port to WebAssembly, as the C library of the system.
FILESEXTRAPATHS:prepend:wasm32 := "${THISDIR}/files:"
SRC_URI:append:wasm32 = " file://0001-Add-a-wasm32-port-for-Linux-guests-of-unkernel.patch \
    file://0002-wasm32-mmap-with-MAP_SHARED.patch \
    file://0003-wasm32-dlopen-for-libraries-that-are-linked-in.patch \
    file://0004-wasm32-signalfd.patch \
    file://0005-wasm32-structures-with-addresses.patch \
    file://0006-wasm32-the-long-struct-input_event.patch \
    file://0007-wasm32-programs-without-fork.patch \
    file://0008-timer_create-no-longjmp-after-a-function-that-returne.patch \
    file://0009-wasm32-preadv-pwritev-SEEK_DATA-and-SEEK_HOLE.patch"
DEPENDS:wasm32 = "virtual/cross-cc linux-libc-headers bsd-headers"

do_configure:wasm32() {
    unset CROSS_COMPILE
    AR=${TARGET_PREFIX}llvm-ar RANLIB=${TARGET_PREFIX}llvm-ranlib CFLAGS="-O2 -Wno-everything" \
        ${S}/configure --target=wasm32 --disable-shared --with-malloc=oldmalloc ${CONFIGUREOPTS}
}
do_compile:wasm32() {
    unset CFLAGS CPPFLAGS LDFLAGS CROSS_COMPILE
    oe_runmake
}
do_install:wasm32() {
    unset CFLAGS CPPFLAGS LDFLAGS CROSS_COMPILE
    oe_runmake install-headers install-libs DESTDIR=${D}
}
# There is no dynamic linker, and a libssp to link is for ELF.
PACKAGES:remove:wasm32 = "ldd"
RDEPENDS:${PN}-dev:wasm32 = "linux-libc-headers-dev bsd-headers-dev"
RPROVIDES:${PN}:wasm32 = ""
ALLOW_EMPTY:${PN}:wasm32 = "1"
