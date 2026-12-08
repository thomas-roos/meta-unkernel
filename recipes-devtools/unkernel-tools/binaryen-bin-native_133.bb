SUMMARY = "Binaryen wasm-opt (upstream release binary), lowers the unkernel kernel to a 32-bit memory"
HOMEPAGE = "https://github.com/WebAssembly/binaryen"
LICENSE = "Apache-2.0"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/Apache-2.0;md5=89aea4e17d99a7cacdbeed46a0096b10"

# The version and checksum unkernel's kernel/build.sh pins.
SRC_URI = "https://github.com/WebAssembly/binaryen/releases/download/version_${PV}/binaryen-version_${PV}-x86_64-linux.tar.gz"
SRC_URI[sha256sum] = "2dc9c7813f5375db93d96ead4b78222fcc3e2677bbb832297af4797782a37489"
S = "${UNPACKDIR}/binaryen-version_${PV}"

COMPATIBLE_HOST = "x86_64.*-linux"
inherit native
INHIBIT_SYSROOT_STRIP = "1"
do_configure[noexec] = "1"
do_compile[noexec] = "1"

do_install() {
	install -D -m 0755 ${S}/bin/wasm-opt ${D}${bindir}/wasm-opt
}
