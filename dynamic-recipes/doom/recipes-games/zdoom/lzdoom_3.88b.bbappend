FILESEXTRAPATHS:prepend := "${THISDIR}/files:"

# Machine unkernel-wasm32: LZDoom draws in software and needs no GL.
WASM_PTEST = ""
WASM_PTEST:wasm32 = "ptest"
inherit_defer ${WASM_PTEST}

# meta-doom's own patch has no Upstream-Status.
ERROR_QA:remove:unkernel-wasm = "patch-status"

SRC_URI:append:wasm32 = " file://0001-CMake-no-position-independent-executable-for-WebAsse.patch \
                          file://0002-cmdlib.h-include-time.h-for-time_t.patch \
                          file://run-ptest"

require zdoom-wasm.inc
