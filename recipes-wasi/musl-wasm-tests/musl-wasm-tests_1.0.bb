SUMMARY = "Tests for musl on wasm32 in an unkernel guest"
DESCRIPTION = "The parts of musl's wasm32 port that its users' own tests do not reach: mmap(), \
the memory of a fork(), and signals around system calls."
HOMEPAGE = "https://unkernel.dev"
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/MIT;md5=0835ade698e0bcf8506ecda2f7b4f302"

SRC_URI = "file://call-test.c \
           file://fork-test.c \
           file://mmap-test.c \
           file://run-ptest \
           file://thread-test.c \
           "
S = "${UNPACKDIR}"

inherit ptest

do_configure[noexec] = True
COMPATIBLE_HOST = "wasm32.*-linux"

do_compile() {
    for t in call-test fork-test mmap-test thread-test; do
        ${CC} ${CFLAGS} -Wall ${S}/$t.c ${LDFLAGS} -o ${B}/$t
    done
}

do_install_ptest() {
    install -m 0755 ${B}/call-test ${B}/fork-test ${B}/mmap-test ${B}/thread-test ${D}${PTEST_PATH}/
}

# Only the tests.
ALLOW_EMPTY:${PN} = "1"
