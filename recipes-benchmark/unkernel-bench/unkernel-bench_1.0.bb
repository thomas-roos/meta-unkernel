SUMMARY = "Work to compare the speed of systems with"
DESCRIPTION = "A small C program for what the kernel and plain C do, and a script \
that also runs gawk, sort, gzip and Python. scripts/bench.py times it on \
unkernel, in WebAssembly and in aarch64, and as unkernel-bench-native on the \
build machine: the same sources and optimisation everywhere."
HOMEPAGE = "https://github.com/thomas-roos/meta-unkernel"
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/MIT;md5=0835ade698e0bcf8506ecda2f7b4f302"

# The native tools it runs, from the same recipes as the target's. gawk-native would
# be the build machine's own (ASSUME_PROVIDED), gzip-native pigz with many threads.
DEPENDS:append:class-native = " coreutils-native gawk-replacement-native gzip-replacement-native python3-native"

SRC_URI = "file://work.c file://unkernel-bench.sh"
S = "${UNPACKDIR}"

RDEPENDS:${PN}:class-target = "coreutils gawk gzip python3-core"

do_configure[noexec] = True

do_compile() {
	${CC} ${CFLAGS} ${LDFLAGS} -pthread ${S}/work.c -o ${B}/work
}

do_install() {
	install -D -m 0755 ${B}/work ${D}${libexecdir}/unkernel-bench/work
	install -D -m 0755 ${S}/unkernel-bench.sh ${D}${bindir}/unkernel-bench
}

BBCLASSEXTEND = "native"
