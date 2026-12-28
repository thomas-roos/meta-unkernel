FILESEXTRAPATHS:prepend := "${THISDIR}/files:"

# DISTRO unkernel-wasm: the same source, as WebAssembly. LZDoom and not GZDoom,
# as it has a software renderer: there is no GL for WebAssembly programs.
WASM_CLASS = ""
WASM_CLASS:class-target:unkernel-wasm = "wasm-cmake ptest"
inherit_defer ${WASM_CLASS}

# meta-doom's own patch has no Upstream-Status.
ERROR_QA:remove:unkernel-wasm = "patch-status"

SRC_URI:append:unkernel-wasm = " file://0001-Build-as-WebAssembly-without-threads.patch \
                                 file://run-ptest"

DEPENDS:remove:class-target:unkernel-wasm = "libsdl2"
DEPENDS:append:class-target:unkernel-wasm = " libsdl2-wasm fts-wasm"

# lemon.c has function definitions from before C89, which C23 no longer takes.
CFLAGS:append:class-native:unkernel-wasm = " -std=gnu17"
# The target's build needs only these; the engine does not compile with a new gcc.
OECMAKE_TARGET_COMPILE:class-native:unkernel-wasm = "re2c lemon zipdir arithchk qnan"
do_install:class-native:unkernel-wasm() {
    install -d ${D}${bindir}
}
EXTRA_OECMAKE:append:unkernel-wasm = " -DCMAKE_POLICY_VERSION_MINIMUM=3.5 -DNO_GTK=ON -DSEND_ANON_STATS=OFF"

OECMAKE_C_FLAGS:append:class-target:unkernel-wasm = " -D_7ZIP_AFFINITY_DISABLE"
# Zig forbids __DATE__, but clang takes it from SOURCE_DATE_EPOCH.
OECMAKE_CXX_FLAGS:append:class-target:unkernel-wasm = " -Wno-date-time"

# --no-gc-sections: the engine finds its classes through sections that nothing refers to.
WASM_CMAKE_LDFLAGS = "-L${WASM_SYSROOT}/lib -Wl,--entry,_start -Wl,--no-gc-sections -Wl,-z,stack-size=1048576 -s"
EXTRA_OECMAKE:append:class-target:unkernel-wasm = " \
    -DFORCE_CROSSCOMPILE=ON -DNO_OPENMP=ON -DTC_USE_SSE2=OFF \
    -DSDL2_INCLUDE_DIR=${WASM_SYSROOT}/include/SDL2 \
    -DSDL2_LIBRARY='${WASM_SYSROOT}/lib/libSDL2.a;${WASM_SYSROOT}/lib/libfts.a'"
