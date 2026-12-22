SUMMARY = "Zig compiler (upstream release binary), for unkernel's kwemu"
HOMEPAGE = "https://ziglang.org"
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://LICENSE;md5=d934d7758eb646c9c6a2162d88427689"

SRC_URI = "https://ziglang.org/download/${PV}/zig-x86_64-linux-${PV}.tar.xz"
SRC_URI[sha256sum] = "70e49664a74374b48b51e6f3fdfbf437f6395d42509050588bd49abe52ba3d00"
S = "${UNPACKDIR}/zig-x86_64-linux-${PV}"

# ponytail: x86_64 build hosts only; add the aarch64 tarball when needed.
COMPATIBLE_HOST = "x86_64.*-linux"
inherit native
# nooelint: oelint.vars.valuequoted - bitbake master reads it as a boolean
INHIBIT_SYSROOT_STRIP = True
do_configure[noexec] = True
do_compile[noexec] = True

do_install() {
	install -d ${D}${libdir}/zig ${D}${bindir}
	cp -r --no-preserve=ownership ${S}/. ${D}${libdir}/zig/
	ln -s ../lib/zig/zig ${D}${bindir}/zig
}
