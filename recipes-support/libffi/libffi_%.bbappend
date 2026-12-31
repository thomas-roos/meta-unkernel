# Its tests are in musl-wasm-tests, as a ptest here would change libffi for all machines.
FILESEXTRAPATHS:prepend:wasm32 := "${THISDIR}/files:"
SRC_URI:append:wasm32 = " file://0001-wasm32-calls-without-Emscripten.patch"
