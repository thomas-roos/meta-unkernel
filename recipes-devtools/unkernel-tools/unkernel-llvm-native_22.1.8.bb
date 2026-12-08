SUMMARY = "clang and lld for the unkernel kernel: WebAssembly target, wasm-ld with unkernel's patches"
DESCRIPTION = "The same LLVM release as oe-core's clang, built for the \
WebAssembly target (plus X86 for the BTF tools' ELF objects), with \
unkernel's kernel/patches/llvm applied to wasm-ld. Installed under \
${libdir}/unkernel-llvm so it does not clash with clang-native."
HOMEPAGE = "https://github.com/pithings/unkernel"
LICENSE = "Apache-2.0-with-LLVM-exception"
LIC_FILES_CHKSUM = "file://llvm/LICENSE.TXT;md5=8a15a0759ef07f2682d2ba4b893c9afe"

# unkernel's kernel/patches/llvm at its own pin, not the kernel's
# UNKERNEL_SRCREV: a kernel bump must not rebuild LLVM. Move it when
# unkernel's LLVM patches (or kernel/build.sh's LLVM_TAG) change.
UNKERNEL_LLVM_SRCREV = "8a09fc177abc18a8b5b92dba0ddb2f1ee2a0ae2f"
SRC_URI = "\
    https://github.com/llvm/llvm-project/releases/download/llvmorg-${PV}/llvm-project-${PV}.src.tar.xz;name=llvm \
    git://github.com/pithings/unkernel;protocol=https;branch=main;name=unkernel;destsuffix=unkernel \
    file://0001-wasm-ld-emit-relocs-write-a-symbol-of-a-discarded-se.patch \
"
SRC_URI[llvm.sha256sum] = "922f1817a0df7b1489272d18134ee0087a8b068828f87ac63b9861b1a9965888"
SRCREV_unkernel = "${UNKERNEL_LLVM_SRCREV}"
SRCREV_FORMAT = "unkernel"
S = "${UNPACKDIR}/llvm-project-${PV}.src"

inherit cmake native python3native

OECMAKE_SOURCEPATH = "${S}/llvm"
EXTRA_OECMAKE = "\
    -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_INSTALL_PREFIX=${libdir}/unkernel-llvm \
    -DLLVM_ENABLE_PROJECTS='clang;lld' \
    -DLLVM_TARGETS_TO_BUILD='WebAssembly;X86' \
    -DLLVM_ENABLE_ASSERTIONS=ON \
    -DLLVM_INSTALL_TOOLCHAIN_ONLY=ON \
    -DLLVM_INCLUDE_TESTS=OFF -DLLVM_INCLUDE_BENCHMARKS=OFF -DLLVM_INCLUDE_EXAMPLES=OFF \
    -DLLVM_ENABLE_ZLIB=OFF -DLLVM_ENABLE_ZSTD=OFF -DLLVM_ENABLE_LIBXML2=OFF \
    -DLLVM_ENABLE_LIBEDIT=OFF -DLLVM_ENABLE_TERMINFO=OFF \
    -DLLVM_PARALLEL_LINK_JOBS=2 \
"

# unkernel's wasm-ld patches (git format-patch, against this release),
# before do_patch, which applies this layer's on top of them.
do_patch[prefuncs] += "unkernel_llvm_patches"
unkernel_llvm_patches() {
	cd ${S}
	# do_patch can rerun without do_unpack; quilt pops its own patches, not these.
	[ ! -e .unkernel-llvm-patches ] || return 0
	for p in ${UNPACKDIR}/unkernel/kernel/patches/llvm/*.patch; do
		patch -p1 < $p
	done
	touch .unkernel-llvm-patches
}
