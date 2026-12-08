SUMMARY = "Node.js (upstream release binary), for unkernel's build tools"
HOMEPAGE = "https://nodejs.org"
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://LICENSE;md5=7294dcbaf2f28a514311606a1daa5df3"

SRC_URI = "https://nodejs.org/dist/v${PV}/node-v${PV}-linux-x64.tar.xz"
SRC_URI[sha256sum] = "2fc22187ff0f84142061112bb34fa8e1f5161172f0735b8aa98ba45917fa2369"
S = "${UNPACKDIR}/node-v${PV}-linux-x64"

# ponytail: x86_64 build hosts only. Only the node binary is installed:
# unkernel's tools need nothing else (no npm).
COMPATIBLE_HOST = "x86_64.*-linux"
inherit native
INHIBIT_SYSROOT_STRIP = "1"
do_configure[noexec] = "1"
do_compile[noexec] = "1"

do_install() {
	install -D -m 0755 ${S}/bin/node ${D}${bindir}/node
}
