SUMMARY = "C++ library for wasm32 programs in an unkernel guest"
DESCRIPTION = "libc++, libc++abi and libunwind's WebAssembly part, from the \
sources that zig brings, built on musl-wasm. Exceptions are WebAssembly's own. \
There are no threads and no fork(). A static library, for the build only; \
the headers are zig's (WASM_CXX in wasm-linux.bbclass)."
HOMEPAGE = "https://libcxx.llvm.org"
LICENSE = "Apache-2.0-with-LLVM-exception"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/Apache-2.0-with-LLVM-exception;md5=0bcd48c3bdfef0c9d9fd17726e4b7dab"

SRC_URI = "file://shims.c"
S = "${UNPACKDIR}"

inherit wasm-linux nopackages
DEPENDS = "${WASM_DEPENDS}"

export ZIG_GLOBAL_CACHE_DIR = "${WORKDIR}/zig-cache"
export ZIG_LOCAL_CACHE_DIR = "${WORKDIR}/zig-cache"

do_configure[noexec] = True

# Left out: the time zone database, 128 bit integers' charconv and what
# libc++abi defines too (new.cpp) or has twice (cxa_noexception.cpp).
do_compile() {
    unset CFLAGS CPPFLAGS CXXFLAGS LDFLAGS
    lib=${WASM_ZIG_LIB}
    rm -rf ${B}/obj ${B}/libc++.a
    mkdir -p ${B}/obj
    {
        for f in $lib/libcxx/src/*.cpp $lib/libcxx/src/filesystem/*.cpp $lib/libcxx/src/ryu/*.cpp; do
            case $f in
            *tzdb*|*time_zone*|*/new.cpp|*int128*) ;;
            *) echo "$f ${B}/obj/cxx-$(basename $(dirname $f))-$(basename $f .cpp).o" ;;
            esac
        done
        for f in $lib/libcxxabi/src/*.cpp; do
            case $f in
            *noexception*) ;;
            *) echo "$f ${B}/obj/abi-$(basename $f .cpp).o" ;;
            esac
        done
    } > ${B}/jobs
    cat > ${B}/cxx1 <<'SCRIPT'
#!/bin/sh
exec ${WASM_CXX} ${WASM_CXXFLAGS} -O2 -w -std=c++23 \
    -DLIBCXX_BUILDING_LIBCXXABI -D_LIBCPP_BUILDING_LIBRARY -D_LIBCXXABI_BUILDING_LIBRARY \
    -I${WASM_ZIG_LIB}/libcxx/src -I${WASM_ZIG_LIB}/libcxxabi/src -I${WASM_ZIG_LIB}/libcxx/libc \
    -c "$1" -o "$2"
SCRIPT
    chmod +x ${B}/cxx1
    xargs -P ${@oe.utils.parallel_make(d, False) or 1} -L1 ${B}/cxx1 < ${B}/jobs
    ${WASM_CC} -isystem $lib/include -I$lib/libunwind/include -fwasm-exceptions -mexception-handling \
        -D_LIBUNWIND_HIDE_SYMBOLS -D__WASM_EXCEPTIONS__ -O2 -w \
        -c $lib/libunwind/src/Unwind-wasm.c -o ${B}/obj/unwind.o
    ${WASM_CC} -O2 -c ${S}/shims.c -o ${B}/obj/shims.o
    zig ar rcs ${B}/libc++.a ${B}/obj/*.o
}

do_install() {
    install -Dm 0644 ${B}/libc++.a ${D}${libdir}/musl-wasm/lib/libc++.a
}
