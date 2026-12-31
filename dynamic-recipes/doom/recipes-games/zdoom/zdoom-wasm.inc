# LZDoom and GZDoom as WebAssembly programs, on machine unkernel-wasm32.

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
# -mno-fork: only the crash handler has it, and it would slow down the whole engine.
TARGET_LDFLAGS:append:class-target:wasm32 = " -Wl,--no-gc-sections -mno-fork"
EXTRA_OECMAKE:append:wasm32 = " \
    -DFORCE_CROSSCOMPILE=ON -DNO_OPENMP=ON -DTC_USE_SSE2=OFF \
    -DSDL2_INCLUDE_DIR=${STAGING_INCDIR}/SDL2 \
    -DSDL2_LIBRARY='${STAGING_LIBDIR}/libSDL2.a;${STAGING_LIBDIR}/libfts.a${SDL2_NEEDS}'"
SDL2_NEEDS = ""
