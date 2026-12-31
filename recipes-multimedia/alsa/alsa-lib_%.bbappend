FILESEXTRAPATHS:prepend:wasm32 := "${THISDIR}/files:"

SRC_URI:append:wasm32 = " file://0001-link-warnings-only-in-ELF-files.patch \
    file://0002-aliases-by-the-compiler-for-WebAssembly.patch"

# WebAssembly's object files have no versions of a symbol.
EXTRA_OECONF:append:wasm32 = " --with-versioned=no"
