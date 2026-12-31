SUMMARY = "Compiler and toolchain infrastructure library for WebAssembly"
DESCRIPTION = "Tools that read, optimise and transform WebAssembly modules, \
wasm-opt first of all. Its Asyncify pass lets a program unwind and rewind its \
stack, which fork() and setjmp() need in WebAssembly."
HOMEPAGE = "https://github.com/WebAssembly/binaryen"
SECTION = "devel"
LICENSE = "Apache-2.0 AND MIT AND Apache-2.0 WITH LLVM-exception"
LIC_FILES_CHKSUM = "file://LICENSE;md5=05d0d46dac54122fe5d835918f47428f \
                    file://third_party/llvm-project/include/llvm/LICENSE.TXT;md5=8a15a0759ef07f2682d2ba4b893c9afe \
                    file://third_party/FP16/LICENSE;md5=998fb0b16ad8a4fb8bd41bf3faf2d21c \
"

SRC_URI = "git://github.com/WebAssembly/binaryen.git;protocol=https;nobranch=1;tag=version_${PV} \
           file://0001-Add-a-pass-for-pages-of-a-second-memory.patch \
           file://run-ptest \
"
SRCREV = "96cb28d3fa8d8a3cb2165579b1543f8f19eeea5f"
UPSTREAM_CHECK_GITTAGREGEX = "version_(?P<pver>\d+(\.\w+)?)"

inherit cmake python3native ptest

# googletest and fuzztest are submodules; the ptest runs the tests that need neither.
EXTRA_OECMAKE = "-DBUILD_TESTS=OFF -DBUILD_SHARED_LIBS=OFF -DENABLE_WERROR=OFF"

do_install_ptest() {
    cp -R --no-preserve=ownership ${S}/check.py ${S}/CHANGELOG.md ${S}/scripts ${S}/test ${D}${PTEST_PATH}/
    # What runs in a browser or needs a compiler.
    rm -rf ${D}${PTEST_PATH}/test/emscripten ${D}${PTEST_PATH}/test/unit
    # For its developers, with bash.
    rm -f ${D}${PTEST_PATH}/scripts/clang-*-diff.sh
}

RDEPENDS:${PN}-ptest += "python3-core python3-difflib python3-json python3-multiprocessing python3-shell"

BBCLASSEXTEND = "native nativesdk"
