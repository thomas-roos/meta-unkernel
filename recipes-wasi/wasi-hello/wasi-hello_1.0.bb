SUMMARY = "The smallest user space program compiled to WebAssembly (WASI)"
DESCRIPTION = "A wasm32-wasi program that runs on the host's own wasm engine \
instead of unkernel's aarch64 JIT. The guest's kernel hands it to kwwasi \
(binfmt_misc, set up by unkernel's kw layer), so it is an ordinary process \
with the guest's files and pipes. The host must serve WASI programs: the web \
page does, the CLI with --wasi."
HOMEPAGE = "https://unkernel.dev"
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/MIT;md5=0835ade698e0bcf8506ecda2f7b4f302"

# Zig brings clang, wasm-ld and wasi-libc; the target's gcc has no wasm.
DEPENDS = "zig-bin-native"

SRC_URI = "file://wasi-hello.c \
           file://run-ptest \
           "
S = "${UNPACKDIR}"

inherit allarch ptest

do_configure[noexec] = True

do_compile() {
    export ZIG_GLOBAL_CACHE_DIR=${B}/zig-cache ZIG_LOCAL_CACHE_DIR=${B}/zig-cache
    zig cc -target wasm32-wasi -O2 -s -Wall -o ${B}/wasi-hello ${S}/wasi-hello.c
}

do_install() {
    install -Dm 0755 ${B}/wasi-hello ${D}${bindir}/wasi-hello
}
