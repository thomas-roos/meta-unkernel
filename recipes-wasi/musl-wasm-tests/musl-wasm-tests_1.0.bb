SUMMARY = "Tests for musl on wasm32 in an unkernel guest"
DESCRIPTION = "The parts of musl's wasm32 port that its users' own tests do not reach: mmap(), \
shared memory, the memory of a fork(), and signals around system calls."
HOMEPAGE = "https://unkernel.dev"
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/MIT;md5=0835ade698e0bcf8506ecda2f7b4f302"

SRC_URI = "file://call-test.c \
           file://cast-test.c \
           file://dlopen-a.c \
           file://dlopen-b.cc \
           file://dlopen-c.c \
           file://dlopen-test.c \
           file://ffi-test.c \
           file://fork-test.c \
           file://indirect-test.c \
           file://mmap-test.c \
           file://nofork-test.c \
           file://run-ptest \
           file://shared-test.c \
           file://signalfd-test.c \
           file://thread-test.c \
           "
S = "${UNPACKDIR}"

DEPENDS = "libffi"

inherit ptest

do_configure[noexec] = True
COMPATIBLE_HOST = "wasm32.*-linux"

do_compile() {
    for t in call-test fork-test mmap-test signalfd-test thread-test; do
        ${CC} ${CFLAGS} -Wall ${S}/$t.c ${LDFLAGS} -o ${B}/$t
    done
    for t in indirect-test shared-test; do
        ${CC} ${CFLAGS} -Wall -mshared-mmap ${S}/$t.c ${LDFLAGS} -o ${B}/$t
    done
    ${CC} ${CFLAGS} -Wall -mno-fork ${S}/nofork-test.c ${LDFLAGS} -o ${B}/nofork-test
    ${CC} ${CFLAGS} ${S}/ffi-test.c ${LDFLAGS} -lffi -o ${B}/ffi-test
    ${CC} ${CFLAGS} -mcall-casts ${S}/cast-test.c ${LDFLAGS} -o ${B}/cast-test
    ${CC} ${CFLAGS} -shared ${S}/dlopen-a.c -o ${B}/liba.so.1
    ${CXX} ${CXXFLAGS} -shared ${S}/dlopen-b.cc -o ${B}/libb.so.2
    ${CC} ${CFLAGS} -shared ${S}/dlopen-c.c -mdlopen=libb.so.2 -o ${B}/libc1.so
    ${CXX} ${CFLAGS} -x c ${S}/dlopen-test.c -x none ${LDFLAGS} -L${B} -mdlopen=liba.so.1 -lc1 -o ${B}/dlopen-test
}

do_install_ptest() {
    install -m 0755 ${B}/call-test ${B}/cast-test ${B}/dlopen-test ${B}/ffi-test ${B}/fork-test ${B}/indirect-test ${B}/mmap-test ${B}/shared-test \
        ${B}/nofork-test ${B}/signalfd-test ${B}/thread-test ${D}${PTEST_PATH}/
}

# Only the tests.
ALLOW_EMPTY:${PN} = "1"
