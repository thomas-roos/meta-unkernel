# The same source as oe-core's fts, for wasm32 programs (wasm-linux.bbclass).
require recipes-core/fts/fts_${PV}.bb

SUMMARY = "fts for wasm32 programs in an unkernel guest"
PROVIDES = "${PN}"
DEPENDS = "${WASM_DEPENDS}"

inherit wasm-linux nopackages

export ZIG_GLOBAL_CACHE_DIR = "${WORKDIR}/zig-cache"
export ZIG_LOCAL_CACHE_DIR = "${WORKDIR}/zig-cache"

# One source file: autotools would only look for a compiler for the target.
do_configure[noexec] = True

do_compile() {
    touch ${B}/config.h
    ${WASM_CC} ${WASM_CFLAGS} -I${B} -I${S} -D_GNU_SOURCE -DHAVE_DECL_MAX=1 -DHAVE_DECL_UINTMAX_MAX=1 -DHAVE_DIRFD=1 \
        -O2 -c ${S}/fts.c -o ${B}/fts.o
    zig ar rcs ${B}/libfts.a ${B}/fts.o
}

do_install() {
    install -Dm 0644 ${B}/libfts.a ${D}${libdir}/musl-wasm/lib/libfts.a
    install -Dm 0644 ${S}/fts.h ${D}${libdir}/musl-wasm/include/fts.h
}
