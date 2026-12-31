# The machines with tune-wasm32.inc: clang by a script, see there. GNU's binutils have no WebAssembly.
FILESEXTRAPATHS:prepend:wasm32 := "${THISDIR}/files:"
SRC_URI:append:wasm32 = " file://wasm-clang file://wasm-asyncify-list.py file://wasm-dlopen-table.py \
    file://wasm-fresh-memory.py file://wasm-localize.py file://wasm-objcopy file://wasm-symver.h file://wasm-ld-gnu"
S:wasm32 = "${UNPACKDIR}"
DEPENDS:wasm32 = "clang-native lld-native llvm-native binaryen-native"

do_install:append:wasm32() {
    rm ${D}${bindir}/${TARGET_PREFIX}clang ${D}${bindir}/${TARGET_PREFIX}clang++
    install -m 0755 ${UNPACKDIR}/wasm-clang ${D}${bindir}/${TARGET_PREFIX}clang
    install -m 0755 ${UNPACKDIR}/wasm-clang ${D}${bindir}/${TARGET_PREFIX}clang++
    install -m 0644 ${UNPACKDIR}/wasm-asyncify-list.py ${UNPACKDIR}/wasm-dlopen-table.py \
        ${UNPACKDIR}/wasm-fresh-memory.py ${UNPACKDIR}/wasm-localize.py ${UNPACKDIR}/wasm-symver.h ${D}${bindir}/
    # For those that ask for GNU's names.
    for tool in ar nm ranlib strip objdump readelf strings; do
        ln -sf ../llvm-$tool ${D}${bindir}/${TARGET_PREFIX}$tool
    done
    for tool in objcopy llvm-objcopy; do
        rm -f ${D}${bindir}/${TARGET_PREFIX}$tool
        install -m 0755 ${UNPACKDIR}/wasm-objcopy ${D}${bindir}/${TARGET_PREFIX}$tool
    done
    install -m 0755 ${UNPACKDIR}/wasm-ld-gnu ${D}${bindir}/${TARGET_PREFIX}ld
}
