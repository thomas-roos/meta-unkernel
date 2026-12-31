SUMMARY = "unkernel's guest tools as a WebAssembly program"
DESCRIPTION = "The console's login shell, the host's terminals and commands, shared \
folders, vsock and hotplug, which unkernel has on its boot disk as an aarch64 program."
HOMEPAGE = "https://unkernel.dev"
LICENSE = "GPL-2.0-or-later"
LIC_FILES_CHKSUM = "file://guest/src/kwbox.c;beginline=1;endline=2;md5=58066c908864b38bb6ddccd048f2d79d"

require recipes-kernel/linux-unkernel/unkernel-src.inc
SRC_URI += "file://none.c"
PV = "0.3.0+git"
S = "${UNKERNEL_SRC}"

COMPATIBLE_HOST = "wasm32.*-linux"
do_configure[noexec] = True

KWBOX_TOOLS = "kwtty kw9p kwvsock kwcmd kwhotplug"

do_compile() {
	for tool in ${KWBOX_TOOLS}; do
		${CC} ${CFLAGS} "-Dmain=${tool}_main" -c ${S}/guest/src/$tool.c -o ${B}/$tool.o
	done
	${CC} ${CFLAGS} ${S}/guest/src/kwbox.c ${UNPACKDIR}/none.c $(printf "${B}/%s.o " ${KWBOX_TOOLS}) ${LDFLAGS} -o ${B}/kwbox
}

do_install() {
	install -D -m 0755 ${B}/kwbox ${D}${bindir}/kwbox
}

# For the boot disk that linux-unkernel makes.
SYSROOT_DIRS += "${bindir}"
