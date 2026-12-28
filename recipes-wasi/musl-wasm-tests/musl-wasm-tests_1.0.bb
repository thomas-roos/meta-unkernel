SUMMARY = "Tests for musl-wasm in an unkernel guest"
DESCRIPTION = "musl-wasm is for the build only and has no package. This is the \
ptest for the parts of it that its users' own tests do not reach: mmap(), \
the memory of a fork(), and signals around system calls."
HOMEPAGE = "https://unkernel.dev"
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/MIT;md5=0835ade698e0bcf8506ecda2f7b4f302"

DEPENDS = "${WASM_DEPENDS}"

SRC_URI = "file://call-test.c \
           file://fork-test.c \
           file://mmap-test.c \
           file://run-ptest \
           "
S = "${UNPACKDIR}"

inherit allarch ptest wasm-linux

export ZIG_GLOBAL_CACHE_DIR = "${WORKDIR}/zig-cache"
export ZIG_LOCAL_CACHE_DIR = "${WORKDIR}/zig-cache"

do_configure[noexec] = True

do_compile() {
    for t in call-test fork-test mmap-test; do
        ${WASM_CC} ${WASM_CFLAGS} -O2 -Wall ${S}/$t.c ${WASM_LDFLAGS} -o ${B}/$t
        wasm_finish ${B}/$t
    done
}

do_install_ptest() {
    install -m 0755 ${B}/call-test ${B}/fork-test ${B}/mmap-test ${D}${PTEST_PATH}/
}

# Only the tests.
ALLOW_EMPTY:${PN} = "1"
