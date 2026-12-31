SUMMARY = "C and C++ compiler for WebAssembly programs, in the guest"
DESCRIPTION = "cc and c++ on machines whose user space is WebAssembly: the same script around \
clang and Binaryen that builds the image (clang-cross), with the image's own clang."
HOMEPAGE = "https://unkernel.dev"
SECTION = "devel"
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/MIT;md5=0835ade698e0bcf8506ecda2f7b4f302"

FILESEXTRAPATHS:prepend := "${THISDIR}/../clang/files:"
SRC_URI = "file://wasm-asyncify-list.py \
           file://wasm-clang \
           file://wasm-dlopen-table.py \
           file://wasm-fresh-memory.py \
           file://wasm-ld-gnu \
           file://wasm-localize.py \
           file://wasm-objcopy \
           file://wasm-symver.h \
           file://hello.c \
           file://hello.cc \
           file://run-ptest \
           "
S = "${UNPACKDIR}"

inherit ptest

COMPATIBLE_HOST = "wasm32.*-linux"
do_configure[noexec] = True
do_compile[noexec] = True

# The script looks for clang in the folder above its own.
do_install() {
    install -d ${D}${bindir}/${TARGET_SYS}
    install -m 0755 ${S}/wasm-clang ${D}${bindir}/${TARGET_SYS}/${TARGET_PREFIX}clang
    install -m 0755 ${S}/wasm-clang ${D}${bindir}/${TARGET_SYS}/${TARGET_PREFIX}clang++
    install -m 0644 ${S}/wasm-asyncify-list.py ${S}/wasm-dlopen-table.py ${S}/wasm-fresh-memory.py \
        ${S}/wasm-localize.py ${S}/wasm-symver.h ${D}${bindir}/${TARGET_SYS}/
    # GNU's names, as clang-cross has them, and the one that OE-Core asks libraries with.
    for tool in ar nm objdump ranlib readelf strip; do
        ln -s ../llvm-$tool ${D}${bindir}/${TARGET_SYS}/${TARGET_PREFIX}$tool
    done
    ln -s ../llvm-readelf ${D}${bindir}/${TARGET_SYS}/eu-readelf
    install -m 0755 ${S}/wasm-objcopy ${D}${bindir}/${TARGET_SYS}/${TARGET_PREFIX}objcopy
    install -m 0755 ${S}/wasm-objcopy ${D}${bindir}/${TARGET_SYS}/${TARGET_PREFIX}llvm-objcopy
    install -m 0755 ${S}/wasm-ld-gnu ${D}${bindir}/${TARGET_SYS}/${TARGET_PREFIX}ld
    for name in cc:clang c++:clang++; do
        printf '#!/bin/sh\nexec %s/%s "$@"\n' ${bindir}/${TARGET_SYS} ${TARGET_PREFIX}${name#*:} > ${D}${bindir}/${name%:*}
        chmod 0755 ${D}${bindir}/${name%:*}
    done
}

do_install_ptest() {
    install -m 0644 ${S}/hello.c ${S}/hello.cc ${D}${PTEST_PATH}/
}

RDEPENDS:${PN} += "bash binaryen clang compiler-rt-staticdev coreutils libcxx-dev libcxx-staticdev \
                   linux-libc-headers-dev musl-dev musl-staticdev python3-core sed"
# A compiler is of no use without the headers.
INSANE_SKIP:${PN} += "dev-deps"
