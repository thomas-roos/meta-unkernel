FILESEXTRAPATHS:prepend:unkernel-tiny := "${THISDIR}/${BPN}:"

# Static: the image needs no C library or dynamic loader of its own.
SRC_URI:append:unkernel-tiny = " file://tiny.cfg"

# DISTRO unkernel-wasm: as WebAssembly, and nearly the same source and configuration.
FILESEXTRAPATHS:prepend:unkernel-wasm := "${THISDIR}/${BPN}:"
SRC_URI:append:unkernel-wasm = " \
    file://wasm.cfg \
    file://0001-ash-start-programs-with-posix_spawn-where-that-is-en.patch \
"
# On the machine unkernel, whose toolchain is for aarch64. unkernel-wasm32 needs none of this.
inherit wasm-linux
DEPENDS:append:unkernel-wasm:aarch64 = " ${WASM_DEPENDS}"
CFLAGS:unkernel-wasm:aarch64 = "${WASM_CFLAGS} -D_GNU_SOURCE -DNAME_MAX=255 -Wno-everything"
HOST_CC_ARCH:unkernel-wasm:aarch64 = ""
LDFLAGS:unkernel-wasm:aarch64 = "${WASM_LDFLAGS}"
EXTRA_OEMAKE:unkernel-wasm:aarch64 = "CC='${WASM_CC}' AR='zig ar' ARCH=wasm32 SKIP_STRIP=y LDLIBS='' \
                              HOSTCC='${BUILD_CC} ${BUILD_LDFLAGS}' HOSTCPP='${BUILD_CPP}'"
do_compile:prepend:unkernel-wasm:aarch64() {
	export ZIG_GLOBAL_CACHE_DIR=${WORKDIR}/zig-cache ZIG_LOCAL_CACHE_DIR=${WORKDIR}/zig-cache
}
do_compile:append:unkernel-wasm:aarch64() {
	for f in busybox busybox.suid busybox.nosuid; do
		[ ! -e $f ] || wasm_finish $f
	done
}
