# clang in WebAssembly: one program with the linker and LLVM's tools in it, under all their names.
# Without a dynamic linker each of them would have LLVM's libraries of its own, 80 MB.
OECMAKE_SOURCEPATH:wasm32 = "${S}/llvm"
DEPENDS:wasm32 = "llvm-tblgen-native zlib zstd"
PACKAGECONFIG:wasm32 = ""
CLANG_TOOLS_EXTRA_FLAGS:wasm32 = ""
# Without this CLANG_TEMPLATE_ABI has no definition: the header asks for __WASM__, clang's name is __wasm__.
CXXFLAGS:append:wasm32 = " -DCLANG_BUILD_STATIC"
# No fork() in it, see the wrapper wasm-clang.
LDFLAGS:append:wasm32 = " -mno-fork"
EXTRA_OECMAKE:append:wasm32 = " \
    -DLLVM_ENABLE_PROJECTS='clang;lld' -DLLVM_TOOL_LLVM_DRIVER_BUILD=ON -DLLVM_TARGETS_TO_BUILD=WebAssembly \
    -DLLVM_DEFAULT_TARGET_TRIPLE=wasm32-unknown-unknown -DLLVM_HOST_TRIPLE=${TARGET_SYS} -DLLVM_TARGET_ARCH=wasm32 \
    -DLLVM_TABLEGEN=${STAGING_BINDIR_NATIVE}/llvm-tblgen -DCLANG_TABLEGEN=${STAGING_BINDIR_NATIVE}/clang-tblgen \
    -DBUILD_SHARED_LIBS=OFF -DLLVM_ENABLE_PIC=OFF -DCMAKE_SKIP_RPATH=ON -DLLVM_ENABLE_PLUGINS=OFF -DCLANG_PLUGIN_SUPPORT=OFF \
    -DLLVM_ENABLE_CRASH_OVERRIDES=OFF -DLLVM_ENABLE_BACKTRACES=OFF -DLLVM_ENABLE_LIBXML2=OFF -DLLVM_ENABLE_LIBEDIT=OFF \
    -DLLVM_INCLUDE_EXAMPLES=OFF -DLLVM_INCLUDE_BENCHMARKS=OFF -DLLVM_INCLUDE_UTILS=OFF -DCLANG_ENABLE_STATIC_ANALYZER=OFF \
"
OECMAKE_TARGET_COMPILE:wasm32 = "llvm-driver clang-resource-headers"
do_install:wasm32() {
    install -d ${D}${bindir} ${D}${libdir}/clang
    install -m 0755 ${B}/bin/llvm ${D}${bindir}/
    for tool in ${B}/bin/*; do
        [ ! -L $tool ] || ln -s llvm ${D}${bindir}/${tool##*/}
    done
    cp -R --no-preserve=ownership ${B}/lib/clang/${MAJOR_VER} ${D}${libdir}/clang/
}
PACKAGES:wasm32 = "${PN}-dbg ${PN}"
FILES:${PN}:wasm32 = "${bindir} ${libdir}/clang"
RDEPENDS:${PN}:wasm32 = ""
RRECOMMENDS:${PN}:wasm32 = ""
RPROVIDES:${PN}:append:wasm32 = " lld llvm-bin"
clang_sysroot_preprocess:wasm32() {
    :
}
