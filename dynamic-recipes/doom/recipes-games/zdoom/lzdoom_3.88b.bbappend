FILESEXTRAPATHS:prepend := "${THISDIR}/files:"

# Machine unkernel-wasm32: LZDoom and not GZDoom, as it has a software renderer:
# there is no GL for WebAssembly programs.
WASM_PTEST = ""
WASM_PTEST:wasm32 = "ptest"
inherit_defer ${WASM_PTEST}

# meta-doom's own patch has no Upstream-Status.
ERROR_QA:remove:unkernel-wasm = "patch-status"

SRC_URI:append:wasm32 = " file://0001-CMake-no-position-independent-executable-for-WebAsse.patch \
                          file://0002-cmdlib.h-include-time.h-for-time_t.patch \
                          file://run-ptest"

# Without bzip2 and zlib CMake takes the native ones.
DEPENDS:append:wasm32 = " bzip2 fts zlib"

# lemon.c has function definitions from before C89, which C23 no longer takes.
CFLAGS:append:class-native:unkernel-wasm = " -std=gnu17"
# The target's build needs only these; the engine does not compile with a new gcc.
OECMAKE_TARGET_COMPILE:class-native:unkernel-wasm = "re2c lemon zipdir arithchk qnan"
# These do without SDL2, whose native recipe needs mesa's. Only CMake asks for it.
# Both names: native.bbclass renames it after the first look, and forgets this line then.
DEPENDS:remove:class-native:unkernel-wasm = "libsdl2 libsdl2-native"
EXTRA_OECMAKE:append:class-native:unkernel-wasm = " -DSDL2_INCLUDE_DIR=/unused -DSDL2_LIBRARY=/unused"
do_install:class-native:unkernel-wasm() {
    install -d ${D}${bindir}
}
EXTRA_OECMAKE:append:unkernel-wasm = " -DCMAKE_POLICY_VERSION_MINIMUM=3.5 -DNO_GTK=ON -DSEND_ANON_STATS=OFF"

CFLAGS:append:wasm32 = " -D_7ZIP_AFFINITY_DISABLE"
# --no-gc-sections: the engine finds its classes through sections that nothing refers to.
TARGET_LDFLAGS:append:pn-lzdoom:wasm32 = " -Wl,--no-gc-sections"
EXTRA_OECMAKE:append:wasm32 = " \
    -DFORCE_CROSSCOMPILE=ON -DNO_OPENMP=ON -DTC_USE_SSE2=OFF \
    -DSDL2_INCLUDE_DIR=${STAGING_INCDIR}/SDL2 \
    -DSDL2_LIBRARY='${STAGING_LIBDIR}/libSDL2.a;${STAGING_LIBDIR}/libfts.a'"
