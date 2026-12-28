# Builds a CMake project as WebAssembly for a guest of unkernel, C++ included.
# Other libraries for wasm install into ${libdir}/musl-wasm too.

inherit cmake wasm-linux

DEPENDS:append = " ${WASM_DEPENDS} libcxx-wasm"

export ZIG_GLOBAL_CACHE_DIR = "${WORKDIR}/zig-cache"
export ZIG_LOCAL_CACHE_DIR = "${WORKDIR}/zig-cache"

# CMake wants one program per tool.
WASM_BIN = "${WORKDIR}/wasm-bin"
OECMAKE_C_COMPILER = "${WASM_BIN}/cc"
OECMAKE_CXX_COMPILER = "${WASM_BIN}/c++"
OECMAKE_AR = "${WASM_BIN}/ar"
# Without -O2 clang takes 16 GB of memory for some files of lzdoom.
OECMAKE_C_FLAGS = "-O2"
OECMAKE_CXX_FLAGS = "-O2"
OECMAKE_C_LINK_FLAGS = ""
OECMAKE_CXX_LINK_FLAGS = ""
WASM_CMAKE_LDFLAGS ?= "-Wl,--entry,_start -Wl,-z,stack-size=1048576 -s"

# CMake knows how to change an RPATH only in ELF.
EXTRA_OECMAKE:append = " -DCMAKE_BUILD_TYPE=Release -DCMAKE_SKIP_RPATH=ON -DCMAKE_BUILD_WITH_INSTALL_RPATH=ON"

do_generate_toolchain_file:append() {
    mkdir -p ${WASM_BIN}
    printf '#!/bin/sh\nexec %s "$@"\n' '${WASM_CC} ${WASM_CFLAGS} -fhosted -ffile-prefix-map=${WORKDIR}=/usr/src -D_GNU_SOURCE -DPATH_MAX=4096 -DNAME_MAX=255' > ${WASM_BIN}/cc
    printf '#!/bin/sh\nexec %s "$@"\n' '${WASM_CXX} ${WASM_CXXFLAGS}' > ${WASM_BIN}/c++
    printf '#!/bin/sh\nexec zig ar "$@"\n' > ${WASM_BIN}/ar
    printf '#!/bin/sh\nexec zig ranlib "$@"\n' > ${WASM_BIN}/ranlib
    chmod 0755 ${WASM_BIN}/*
    cat >> ${WORKDIR}/toolchain.cmake <<EOF
set( CMAKE_SYSTEM_PROCESSOR wasm32 )
unset( CMAKE_SYSROOT )
set( CMAKE_RANLIB ${WASM_BIN}/ranlib CACHE FILEPATH "" FORCE )
set( CMAKE_FIND_ROOT_PATH ${WASM_SYSROOT} )
set( CMAKE_FIND_ROOT_PATH_MODE_PROGRAM NEVER )
set( CMAKE_EXE_LINKER_FLAGS_INIT "${WASM_CMAKE_LDFLAGS}" )
set( CMAKE_C_STANDARD_LIBRARIES "${WASM_SYSROOT}/lib/libc++.a ${WASM_SYSROOT}/lib/libc.a" CACHE STRING "" FORCE )
set( CMAKE_CXX_STANDARD_LIBRARIES "${WASM_SYSROOT}/lib/libc++.a ${WASM_SYSROOT}/lib/libc.a" CACHE STRING "" FORCE )
EOF
}
