# Compiles a Linux program to WebAssembly, for a guest of unkernel: with zig's
# clang and musl-wasm. For a recipe or bbappend: put WASM_CC, WASM_CFLAGS and
# WASM_LDFLAGS where the build wants them, then run wasm_finish on the program.

WASM_DEPENDS = "zig-bin-native binaryen-native musl-wasm"
WASM_SYSROOT = "${STAGING_LIBDIR}/musl-wasm"

WASM_CC = "zig cc -target wasm32-freestanding -nostdinc -isystem ${WASM_SYSROOT}/include"
# An undeclared function would become a call with the wrong signature: a trap.
WASM_CFLAGS = "-mbulk-memory -D__linux__ -D__unix__ -Dlinux \
               -Werror=implicit-function-declaration"
# -g: wasm_finish needs the names of the functions, and strips them.
# shortcut: a handler that is the first function of a program has address 1, SIG_IGN, and never runs. zig has no --table-base; machine unkernel-wasm32 (clang) has it.
WASM_LDFLAGS = "-g ${WASM_SYSROOT}/lib/libc.a -Wl,--entry,_start -Wl,-z,stack-size=1048576"

# C++, with libcxx-wasm: exceptions, but no threads. Such a program has no fork(),
# and does not go through wasm_finish: Asyncify cannot do exceptions.
WASM_ZIG_LIB = "${STAGING_LIBDIR_NATIVE}/zig/lib"
# -I: zig puts its own headers before those of -isystem, and libc++'s wrap them.
WASM_CXX = "zig c++ -target wasm32-freestanding -nostdinc -nostdinc++ \
            -I${WASM_ZIG_LIB}/libcxx/include -I${WASM_ZIG_LIB}/libcxxabi/include \
            -isystem ${WASM_ZIG_LIB}/libunwind/include -isystem ${WASM_ZIG_LIB}/include \
            -isystem ${WASM_SYSROOT}/include"
# What zig would tell its libc++ about a musl target. -fhosted: a normal main().
WASM_CXXFLAGS = "-mbulk-memory -D__linux__ -D__unix__ -Dlinux -D_GNU_SOURCE -DPATH_MAX=4096 -DNAME_MAX=255 \
                 -fhosted -fwasm-exceptions -mexception-handling \
                 -ffile-prefix-map=${WORKDIR}=/usr/src \
                 -D_LIBCPP_ABI_VERSION=1 -D_LIBCPP_ABI_NAMESPACE=__1 \
                 -D_LIBCPP_HAS_THREADS=1 -D_LIBCPP_HAS_THREAD_API_PTHREAD=1 \
                 -D_LIBCPP_HAS_THREAD_API_EXTERNAL=0 -D_LIBCPP_HAS_THREAD_API_WIN32=0 \
                 -D_LIBCPP_HAS_THREAD_API_C11=0 -D_LIBCPP_HAS_MONOTONIC_CLOCK=1 \
                 -D_LIBCPP_HAS_TERMINAL=1 -D_LIBCPP_HAS_MUSL_LIBC=1 \
                 -D_LIBCPP_HAS_VENDOR_AVAILABILITY_ANNOTATIONS=0 -D_LIBCPP_HAS_FILESYSTEM=1 \
                 -D_LIBCPP_HAS_RANDOM_DEVICE=1 -D_LIBCPP_HAS_LOCALIZATION=1 -D_LIBCPP_HAS_UNICODE=1 \
                 -D_LIBCPP_HAS_WIDE_CHARACTERS=1 -D_LIBCPP_HAS_NO_STD_MODULES \
                 -D_LIBCPP_HAS_TIME_ZONE_DATABASE=0 -D_LIBCPP_PSTL_BACKEND_SERIAL \
                 -D_LIBCPP_HARDENING_MODE_DEFAULT=2 -D_LIBCPP_HARDENING_MODE=2 \
                 -D_LIBCPP_ASSERTION_SEMANTIC_DEFAULT=2 \
                 -D_LIBCPP_DISABLE_VISIBILITY_ANNOTATIONS -D_LIBCXXABI_DISABLE_VISIBILITY_ANNOTATIONS"

# wasm_finish <program>...: gives it fork() and setjmp() (Asyncify, only for the functions that need it), and optimises.
WASM_FEATURES = "--enable-bulk-memory --enable-sign-ext --enable-mutable-globals \
                 --enable-nontrapping-float-to-int --enable-multivalue --enable-reference-types \
                 --enable-exception-handling"
wasm_finish() {
    for f in "$@"; do
        wasm-opt $f ${WASM_FEATURES} -S -o $f.wat
        python3 ${WASM_SYSROOT}/wasm-asyncify-list.py < $f.wat > $f.list
        # Without one of them it needs no pass, and an empty list would mean all functions.
        asyncify=
        [ ! -s $f.list ] || asyncify="--asyncify --pass-arg=asyncify-onlylist@@$f.list"
        wasm-opt $f ${WASM_FEATURES} $asyncify -O2 --strip-debug -o $f.opt
        chmod 0755 $f.opt
        mv $f.opt $f
        rm $f.wat $f.list
    done
}
