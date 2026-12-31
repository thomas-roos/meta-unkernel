# What OE-Core's tables of architectures have for the others. tune-wasm32.inc inherits it.

SITEINFO_EXTRA_DATAFUNCS += "wasm32_siteinfo"
def wasm32_siteinfo(archinfo, osinfo, targetinfo, d):
    archinfo["wasm32"] = "endian-little bit-32 wasm32"
    return archinfo, osinfo, targetinfo

# clang-cross has the tools under GNU's names too. gcc and its libraries cannot be built.
PREFERRED_PROVIDER_virtual/cross-binutils:wasm32 = "clang-cross-${TARGET_ARCH}"
BASE_DEFAULT_DEPS:wasm32 = "virtual/cross-cc virtual/libc"
# TC_CXX_RUNTIME = "llvm" would do this too, but with a libgcc_s.so that has versions.
PROVIDES:append:pn-compiler-rt:wasm32 = " libgcc"
PREFERRED_PROVIDER_libgcc:wasm32 = "compiler-rt"
RPROVIDES:${PN}:append:pn-compiler-rt:wasm32 = " libgcc"
# A program has it linked in, so the package for the image has no files. Recipes name it still.
ALLOW_EMPTY:compiler-rt:pn-compiler-rt:wasm32 = "1"
PACKAGECONFIG:pn-libcxx:wasm32 = "exceptions llvm-unwind"
# The names of libunwind are exported with __declspec() where there is no ELF.
CFLAGS:append:pn-libcxx:wasm32 = " -fwasm-exceptions -D_LIBUNWIND_HIDE_SYMBOLS"
CXXFLAGS:append:pn-libcxx:wasm32 = " -D_LIBUNWIND_HIDE_SYMBOLS"
# Static only: its libc++.so is a script for the linker, which wasm-ld does not know.
EXTRA_OECMAKE:append:pn-libcxx:wasm32 = " -DLIBCXX_ENABLE_SHARED=OFF -DLIBCXXABI_ENABLE_SHARED=OFF -DLIBUNWIND_ENABLE_SHARED=OFF"
# With them every program that throws needs libunwind.cpp, whose unw_backtrace() is not for WebAssembly.
EXTRA_OECMAKE:append:pn-libcxx:wasm32 = " -DLIBUNWIND_ENABLE_ASSERTIONS=OFF"
CXXFLAGS:append:pn-libcxx:wasm32 = " -DNDEBUG"
CFLAGS:append:pn-libcxx:wasm32 = " -DNDEBUG"
# Those of ELF.
TARGET_LDFLAGS:wasm32 = ""

# Both use elfutils and are for ELF. clang-cross strips a program when it links it.
INHIBIT_PACKAGE_DEBUG_SPLIT:wasm32 = True
INHIBIT_PACKAGE_STRIP:wasm32 = True

# There is no dynamic linker. A shared library is a static one, see wasm-clang.
DISABLE_STATIC:class-target = ""
# CMake knows how to change an RPATH only in ELF.
EXTRA_OECMAKE:append:wasm32 = " -DCMAKE_SKIP_RPATH=ON"

# libpsx has assembly for each architecture. It is for programs with threads. The ptest needs it.
EXTRA_OEMAKE:append:pn-libcap:wasm32 = " PTHREADS=no"
PTEST_ENABLED:pn-libcap:wasm32 = "0"

# perl-cross reads these from ELF files. Without -Uusedl the modules would be loaded at run time.
# Not as a file with hints in perl-cross: perl-native uses that too, and most native recipes perl-native.
PACKAGECONFIG_CONFARGS:append:pn-perl:wasm32 = " \
    -Dcharsize=1 -Dshortsize=2 -Dintsize=4 -Dlongsize=4 -Dptrsize=4 -Dlonglongsize=8 \
    -Ddoublesize=8 -Dlongdblsize=16 -Dsizesize=4 -Dfpossize=16 -Dlseeksize=8 \
    -Duidsize=4 -Dgidsize=4 -Dtimesize=8 -Dbyteorder=12345678 -Uusedl"

# For 64 bits perl-cross has printf's "Ld", which musl refuses. This is so on every machine of 32 bits with musl.
do_configure:prepend:pn-perl:wasm32() {
    sed -i "s/'\"L\([diouxX]\)\"'/'\"ll\1\"'/" ${B}/cnf/configure_pfmt.sh
    grep -q "define ivdformat '\"lld\"'" ${B}/cnf/configure_pfmt.sh || bbfatal "perl-cross has changed: configure_pfmt.sh"
}

# openssl's own way to add an architecture.
WASM32_OPENSSL_CONF = "${@bb.utils.which(d.getVar('BBPATH'), 'site/openssl/wasm32.conf')}"
WASM32_OPENSSL_CONF[vardepvalue] = ""
do_configure[file-checksums] .= "${@' ${WASM32_OPENSSL_CONF}:True' if d.getVar('PN') == 'openssl' else ''}"
do_configure:prepend:pn-openssl:wasm32() {
    # From here, as the path gets into a file of the ptest.
    install -D -m 0644 ${WASM32_OPENSSL_CONF} ${S}/wasm32/wasm32.conf
    export OPENSSL_LOCAL_CONFIG_DIR=${S}/wasm32
}

# What these need in each program with them, see docs/webassembly-port-notes.md: buffers that another
# process or the graphics card has too, or structures with addresses in them (libudev's socket
# filter), and calls by pointers of another type.
LDFLAGS:append:pn-eudev:wasm32 = " -mshared-mmap"
LDFLAGS:append:pn-wayland:wasm32 = " -mshared-mmap"
LDFLAGS:append:pn-libdrm:wasm32 = " -mshared-mmap"
LDFLAGS:append:pn-glib-2.0:wasm32 = " -mcall-casts"

# ICU makes assembly for ELF of its data. In a file of its own instead, and without uconv, which has more.
EXTRA_OECONF:append:pn-icu:wasm32 = " --with-data-packaging=archive --disable-extras"
TARGET_CXXFLAGS:append:pn-icu:wasm32 = ' -DICU_DATA_DIR=\""${datadir}/${BPN}/${PV}\""'
do_compile:prepend:pn-icu:wasm32() {
    # Its makefile writes there before it makes it.
    mkdir -p ${B}/data/out/tmp
}

# Mesa takes intptr_t for int, which has the same size but is long here.
CFLAGS:append:pn-mesa:wasm32 = " -Wno-error=format"

# What rust-target-config.bbclass asks for, also for recipes that only could use Rust, such as Mesa.
DATA_LAYOUT[wasm32] = "e-m:e-p:32:32-p10:8:8-p20:8:8-i64:64-i128:128-n32:64-S128-ni:1:10:20"
TARGET_ENDIAN[wasm32] = "little"
TARGET_POINTER_WIDTH[wasm32] = "32"
TARGET_C_INT_WIDTH[wasm32] = "32"
MAX_ATOMIC_WIDTH[wasm32] = "64"

# No closures in libffi, so no ctypes.
DEPENDS:remove:pn-python3:wasm32 = "libffi"
CACHED_CONFIGUREVARS:append:pn-python3:wasm32 = " py_cv_module__ctypes=n/a py_cv_module__ctypes_test=n/a"
# These modules are part of the program, no files of their own.
ALLOW_EMPTY:python3-codecs:pn-python3:wasm32 = "1"
ALLOW_EMPTY:python3-gdbm:pn-python3:wasm32 = "1"
ALLOW_EMPTY:python3-mmap:pn-python3:wasm32 = "1"
ALLOW_EMPTY:python3-resource:pn-python3:wasm32 = "1"
ALLOW_EMPTY:python3-syslog:pn-python3:wasm32 = "1"

# A write-ahead log needs memory shared with a file. Without it SQLite keeps its rollback journal.
CFLAGS:append:pn-sqlite3:wasm32 = " -DSQLITE_OMIT_WAL"

# perl-cross builds a built-in module with "make static", which leaves out its .pm files.
do_configure:append:pn-perl:wasm32() {
    sed -i 's/LINKTYPE=static static$/LINKTYPE=static/' ${B}/Makefile
    grep -q 'LINKTYPE=static$' ${B}/Makefile || bbfatal "perl-cross's Makefile has changed"
    # The modules in a module's directory: perl-cross only links the module itself.
    sed -i '/^static_pmn = /a static_pmn += $(addprefix Encode::,Byte CN EBCDIC JP KR Symbol TW Unicode)' ${B}/Makefile
    grep -q '^static_pmn += ' ${B}/Makefile || bbfatal "perl-cross's Makefile has changed"
}

# Only for linking perl again, and with paths of the build.
do_install:append:pn-perl:wasm32() {
    find ${D} -name extralibs.ld -delete
    find ${D}${libdir}/perl5 -type d -empty -delete
}
do_install_ptest:append:pn-perl:wasm32() {
    find ${D}${PTEST_PATH} \( -name extralibs.ld -o -name ext.libs \) -delete
}

# oe.kernel.map_kernel_arch() has no such table. The guest's kernel has arm64's ABI.
# shortcut: replaces the function, until OE-Core's knows wasm32.
def wasm32_kernel_arch(d):
    import oe.kernel
    known = oe.kernel.map_kernel_arch
    if not hasattr(known, "wasm32"):
        def map_kernel_arch(d):
            return "arm64" if d.getVar("TARGET_ARCH") == "wasm32" else known(d)
        map_kernel_arch.wasm32 = True
        oe.kernel.map_kernel_arch = map_kernel_arch
    return ""
WASM32_KERNEL_ARCH := "${@wasm32_kernel_arch(d)}"

SKIP_RECIPE[libucontext] = "WebAssembly cannot switch stacks"

# Without a dynamic linker perl has no DynaLoader. It is a fallback for XSLoader here, and CBuilder builds shared libraries with it.
RDEPENDS:perl-module-compress-raw-bzip2:remove:pn-perl:wasm32 = "perl-module-dynaloader"
RDEPENDS:perl-module-compress-raw-zlib:remove:pn-perl:wasm32 = "perl-module-dynaloader"
RDEPENDS:perl-module-digest-sha:remove:pn-perl:wasm32 = "perl-module-dynaloader"
RDEPENDS:perl-module-extutils-cbuilder-base:remove:pn-perl:wasm32 = "perl-module-dynaloader"
RDEPENDS:perl-module-sys-syslog:remove:pn-perl:wasm32 = "perl-module-dynaloader"
# perl makes these packages while it packages, so BitBake does not look at their dependencies by itself.
WASM32_PERL_VARDEPS = "${@' '.join('RDEPENDS:perl-module-' + m for m in 'compress-raw-bzip2 compress-raw-zlib digest-sha extutils-cbuilder-base sys-syslog'.split())}"
do_package[vardeps] .= "${@' ' + d.getVar('WASM32_PERL_VARDEPS') if d.getVar('PN') == 'perl' else ''}"

# No gcc for the target, so tests cannot compile there. elfutils' are about ELF files.
RDEPENDS:python3-ptest:remove:wasm32 = "gcc gcc-symlinks g++ libgcc"
do_install:append:pn-python3:wasm32() {
    # The engine's own stack ends first in these, unseen by the program. Python skips them on WASI for that.
    f=${D}${libdir}/python${PYTHON_MAJMIN}/test/support/__init__.py
    grep -q '^    return unittest.skipIf(is_wasi, "Exhausts stack on WASI")' $f || bbfatal "Python's test/support has changed"
    sed -i 's/skipIf(is_wasi, "Exhausts stack on WASI")/skipIf(True, "Exhausts stack in WebAssembly")/' $f
}
# One for each job.
do_install_ptest:append:pn-python3:wasm32() {
    sed -i 's/ -j 4//' ${D}${PTEST_PATH}/run-ptest
}
PTEST_ENABLED:pn-elfutils:wasm32 = "0"
# Its demangler is looked for in libstdc++, which only gcc has, and versions of symbols are for a dynamic linker.
EXTRA_OECONF:append:pn-elfutils:wasm32 = " --disable-demangler --disable-symbol-versioning"

# A shared mapping of a file is not possible.
EXTRA_OECONF:append:pn-gdbm:wasm32 = " --disable-memory-mapped-io"
