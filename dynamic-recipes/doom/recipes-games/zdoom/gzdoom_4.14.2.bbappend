require zdoom-wasm.inc

FILESEXTRAPATHS:prepend:wasm32 := "${THISDIR}/files:"
SRC_URI:append:wasm32 = " file://0001-gzdoom-include-what-is-used.patch \
    file://0002-gzdoom-no-check-for-64-bit-addresses-in-WebAssembly.patch \
    file://0003-gzdoom-no-objects-in-variable-arguments.patch"
CFLAGS:append:wasm32 = " -DZ7_AFFINITY_DISABLE"

# Without the two that LZDoom has.
OECMAKE_TARGET_COMPILE:class-native:unkernel-wasm = "re2c lemon zipdir"

# What SDL2 loads by name for GL, and Mesa's libgbm its driver.
TARGET_LDFLAGS:append:class-target:wasm32 = " -mdlopen=libEGL.so.1 -mdlopen=libGLESv2.so.2 -mdlopen=gbm/dri_gbm.so"
# What SDL2 is linked with for KMS.
SDL2_NEEDS = ";${STAGING_LIBDIR}/libdrm.so;${STAGING_LIBDIR}/libgbm.so"
DEPENDS:append:class-target:wasm32 = " libdrm virtual/egl virtual/libgles2 virtual/libgbm"

# libfts.a comes with zdoom-wasm.inc; what CMake makes of musl-fts.pc is a list with ";".
EXTRA_OECMAKE:append:class-target:wasm32 = " -DHAVE_FTS=1"
