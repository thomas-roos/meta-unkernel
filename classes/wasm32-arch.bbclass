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
RPROVIDES:compiler-rt:append:wasm32 = " libgcc"
# A program has it linked in, so the package for the image has no files. Recipes name it still.
ALLOW_EMPTY:compiler-rt:pn-compiler-rt:wasm32 = "1"
PACKAGECONFIG:pn-libcxx:wasm32 = "exceptions llvm-unwind"
# The names of libunwind are exported with __declspec() where there is no ELF.
CFLAGS:append:pn-libcxx:wasm32 = " -fwasm-exceptions -D_LIBUNWIND_HIDE_SYMBOLS"
CXXFLAGS:append:pn-libcxx:wasm32 = " -D_LIBUNWIND_HIDE_SYMBOLS"
# Static only: its libc++.so is a script for the linker, which wasm-ld does not know.
EXTRA_OECMAKE:append:pn-libcxx:wasm32 = " -DLIBCXX_ENABLE_SHARED=OFF -DLIBCXXABI_ENABLE_SHARED=OFF -DLIBUNWIND_ENABLE_SHARED=OFF"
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

# The recipe asks for threads in the function. A -Uusethreads after it reaches only the first of perl-cross's two passes.
python () {
    if d.getVar('PN') == 'perl' and 'wasm32' in d.getVar('OVERRIDES').split(':'):
        configure = d.getVar('do_configure', False)
        if '-Dusethreads' not in configure:
            bb.fatal("perl's do_configure has changed: no -Dusethreads")
        d.setVar('do_configure', configure.replace('-Dusethreads', '-Uusethreads'))
}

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

# libffi has WebAssembly only in a page with JavaScript, by Emscripten. Without it: no ctypes.
DEPENDS:remove:pn-python3:wasm32 = "libffi"
CACHED_CONFIGUREVARS:append:pn-python3:wasm32 = " py_cv_module__ctypes=n/a py_cv_module__ctypes_test=n/a"
# These modules are part of the program, no files of their own.
ALLOW_EMPTY:python3-codecs:pn-python3:wasm32 = "1"
ALLOW_EMPTY:python3-gdbm:pn-python3:wasm32 = "1"
ALLOW_EMPTY:python3-mmap:pn-python3:wasm32 = "1"
ALLOW_EMPTY:python3-resource:pn-python3:wasm32 = "1"
ALLOW_EMPTY:python3-syslog:pn-python3:wasm32 = "1"

# perl-cross builds a built-in module with "make static", which leaves out its .pm files.
do_configure:append:pn-perl:wasm32() {
    sed -i 's/LINKTYPE=static static$/LINKTYPE=static/' ${B}/Makefile
    grep -q 'LINKTYPE=static$' ${B}/Makefile || bbfatal "perl-cross's Makefile has changed"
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
# Nor are there threads: a program that finds "require threads" to work waits for one for ever.
RDEPENDS:perl-module-perl5db:remove:pn-perl:wasm32 = "perl-module-threads perl-module-threads-shared"
RDEPENDS:perl-module-thread:remove:pn-perl:wasm32 = "perl-module-threads perl-module-threads-shared"
RDEPENDS:perl-module-thread-queue:remove:pn-perl:wasm32 = "perl-module-threads perl-module-threads-shared"
# perl makes these packages while it packages, so BitBake does not look at their dependencies by itself.
WASM32_PERL_VARDEPS = "${@' '.join('RDEPENDS:perl-module-' + m for m in 'compress-raw-bzip2 compress-raw-zlib digest-sha extutils-cbuilder-base sys-syslog perl5db thread thread-queue'.split())}"
do_package[vardeps] .= "${@' ' + d.getVar('WASM32_PERL_VARDEPS') if d.getVar('PN') == 'perl' else ''}"

# No gcc for the target, so tests cannot compile there. elfutils' are about ELF files.
RDEPENDS:python3-ptest:remove:wasm32 = "gcc gcc-symlinks g++ libgcc"
# Python knows by the platform's name whether there are threads, and its tests wait for them otherwise.
do_install:append:pn-python3:wasm32() {
    f=${D}${libdir}/python${PYTHON_MAJMIN}/test/support/threading_helper.py
    grep -q '^can_start_thread = ' $f || bbfatal "Python's threading_helper.py has changed"
    sed -i 's/^can_start_thread = .*/can_start_thread = False/' $f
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

# No threads: pthread_create() fails, and these use some without being asked.
# xz's signals.c needs the function that mythread.h leaves out for WASI.
EXTRA_OECONF:append:pn-xz:wasm32 = " --disable-threads"
CFLAGS:append:pn-xz:wasm32 = " -Dmythread_sigmask=sigprocmask"
EXTRA_OEMAKE:append:pn-zstd:wasm32 = " HAVE_THREAD=0"

# Its event loop would be a thread. There are none.
EXTRA_OECONF:append:pn-tcl8:wasm32 = " --disable-threads"
# A shared mapping of a file is not possible.
EXTRA_OECONF:append:pn-gdbm:wasm32 = " --disable-memory-mapped-io"
