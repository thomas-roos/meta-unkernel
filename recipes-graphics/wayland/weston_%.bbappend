# A program in WebAssembly has what it loads by name linked in (docs/webassembly-port-notes.md).
# Weston's modules are built after it, so it is linked once more with them.
do_compile:append:wasm32() {
    # The first is what Mesa's libgbm loads.
    modules="-mdlopen=gbm/dri_gbm.so"
    for m in $(find . -name '*.so' ! -name 'lib*' ! -path './tests/*' | sed 's,^\./,,' | sort); do
        modules="$modules -mdlopen=$m"
    done
    eval "$(ninja -t commands frontend/weston | tail -n 1) -L. $modules"
}

# Data of the libraries in it: no package needs a library here, so nothing else brings them.
RDEPENDS:${PN}:append:wasm32 = " fontconfig libinput"
