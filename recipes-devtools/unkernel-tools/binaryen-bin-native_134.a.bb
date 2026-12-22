SUMMARY = "Binaryen wasm-opt (upstream release binary), lowers the unkernel kernel to a 32-bit memory"
DESCRIPTION = "wasm-opt from Binaryen's release binaries, at the version unkernel's kernel/build.sh pins (134.a: older ones drop atomic.fence in -O2, which breaks the SMP kernel)."
HOMEPAGE = "https://github.com/WebAssembly/binaryen"
LICENSE = "Apache-2.0"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/Apache-2.0;md5=89aea4e17d99a7cacdbeed46a0096b10"

# The version and checksum unkernel's kernel/build.sh pins.
SRC_URI = "https://github.com/WebAssembly/binaryen/releases/download/version_${PV}/binaryen-version_${PV}-x86_64-linux.tar.gz"
SRC_URI[sha256sum] = "1d36402f83ccef82f7d53ed5cc4a1f55b73b4e9e141e469397cdcdc33d46f6dd"
S = "${UNPACKDIR}/binaryen-version_${PV}"

COMPATIBLE_HOST = "x86_64.*-linux"
inherit native
# nooelint: oelint.vars.valuequoted - bitbake master reads it as a boolean
INHIBIT_SYSROOT_STRIP = True
do_configure[noexec] = True
do_compile[noexec] = True

do_install() {
	install -D -m 0755 ${S}/bin/wasm-opt ${D}${bindir}/wasm-opt
}
