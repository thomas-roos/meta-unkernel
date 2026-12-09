SUMMARY = "unkernel's Linux kernel (WebAssembly)"
DESCRIPTION = "Linux ${PV} with unkernel's arch/wasm patches, configured \
with kw_defconfig plus the fragments in UNKERNEL_KERNEL_FRAGMENTS, linked \
with kwemu (unkernel's aarch64 user mode). Deploys vmlinux.wasm (wasm64), vmlinux32.wasm (32-bit memory) and \
unkernel.wasm: vmlinux32.wasm bundled with the base initramfs of unkernel's \
npm release, which boots with `npx unkernel unkernel.wasm`."
HOMEPAGE = "https://github.com/pithings/unkernel"
LICENSE = "GPL-2.0-only & MIT"
LIC_FILES_CHKSUM = "file://COPYING;md5=6bc538ed5bd9a7fc9398086aedcd7e46"

# unkernel's repository: its arch/wasm series, kwemu, fake-llvm and bundle.mjs.
# Keep it at the commit of the npm release the recipes use (UNKERNEL_NPM_VERSION
# and unkernel-web's UNKERNEL_VERSION end in its short hash).
UNKERNEL_SRCREV = "e33fa0cd7c874eda0f3d586eb58832b14ccea7b1"
SRC_URI += "\
    git://github.com/pithings/unkernel;protocol=https;branch=main;name=unkernel;destsuffix=unkernel \
"
SRCREV_unkernel = "${UNKERNEL_SRCREV}"
UNKERNEL_SRC = "${UNPACKDIR}/unkernel"

# unkernel's kernel/build.sh LINUX_BASE is the v7.3.8 tag; its arch/wasm
# series applies on top (unkernel_kernel_patches).
SRC_URI += "\
    https://cdn.kernel.org/pub/linux/kernel/v7.x/linux-${PV}.tar.xz;name=linux \
    https://registry.npmjs.org/unkernel/-/unkernel-${UNKERNEL_NPM_VERSION}.tgz;subdir=unkernel-npm;name=npm \
    file://tools/rebundle.mjs \
"
# Fixes to the arch/wasm port, applied on top of unkernel's series.
SRC_URI += "\
    file://patches/0001-scripts-kallsyms-data-section.patch \
    file://patches/0002-wasm-bound-the-nofault-kernel-accessors-by-the-linear-memory.patch \
"
SRC_URI[linux.sha256sum] = "92e118f37ec9971bb20f91144cc5907fac4af7899f60109681ce2462e0e22eec"
# The base initramfs comes from this release (KW_ABI_VERSION 6, as at
# UNKERNEL_SRCREV). Same version as unkernel-web.
UNKERNEL_NPM_VERSION = "0.3.0-261208-e33fa0c"
SRC_URI[npm.sha256sum] = "0b150f2c66cba963174b7a90ff82a08b4a1e536b022313e19a893f5f78a24926"

S = "${UNPACKDIR}/linux-${PV}"
B = "${WORKDIR}/build"

# Config fragments (files/config/<name>.config, e.g. from a bbappend),
# merged after kw_defconfig. Empty: upstream's kw_defconfig as it is.
UNKERNEL_KERNEL_FRAGMENTS ??= ""
# Extra make arguments for the kernel build (e.g. PAHOLE=).
UNKERNEL_MAKE_ARGS ??= ""

DEPENDS = "unkernel-llvm-native zig-bin-native nodejs-bin-native binaryen-bin-native \
           bc-native bison-native flex-native openssl-native elfutils-native zlib-native"
INHIBIT_DEFAULT_DEPS = "1"

inherit deploy nopackages python3native
PACKAGE_ARCH = "${MACHINE_ARCH}"
COMPATIBLE_MACHINE = "unkernel"

# unkernel's arch/wasm series lives in its git tree (not in SRC_URI); patches
# in SRC_URI (from bbappends) apply on top of it: run it before do_patch.
do_patch[prefuncs] += "unkernel_kernel_patches"
unkernel_kernel_patches() {
	cd ${S}
	# do_patch can rerun without do_unpack; quilt pops its own patches, not these.
	[ ! -e .unkernel-series ] || return 0
	for p in $(cat ${UNKERNEL_SRC}/kernel/patches/linux/series); do
		patch -p1 < ${UNKERNEL_SRC}/kernel/patches/linux/$p
	done
	touch .unkernel-series
	# kernel/build.sh: include/kw_emu.h is the source of truth.
	cp ${UNKERNEL_SRC}/include/kw_emu.h arch/wasm/include/asm/kw_emu.h
}

UNKERNEL_LLVM = "${STAGING_LIBDIR_NATIVE}/unkernel-llvm/bin"

# kernel/build.sh build_kernel, without its git bookkeeping.
kw_make() {
	# unkernel-llvm's clang first (tools in UNKERNEL_MAKE_ARGS may run it).
	export PATH=${B}/toolchain:$PATH
	oe_runmake -C ${S} O=${B} ARCH=wasm \
		LLVM=${UNKERNEL_SRC}/kernel/tools/fake-llvm/ REAL_LLVM=${B}/toolchain/ \
		CROSS_COMPILE=wasm64-unknown-unknown- \
		HOSTCC="${BUILD_CC} ${BUILD_CFLAGS} ${BUILD_LDFLAGS}" HOSTLD="${BUILD_LD}" HOSTAR="${BUILD_AR}" \
		KWEMU=${B}/kwemu/lib/libkwemu.a \
		${UNKERNEL_MAKE_ARGS} "$@"
}

# kw_config <dir> <arch configs>: kw_defconfig (plus kw_smp.config for the
# SMP kernel), then UNKERNEL_KERNEL_FRAGMENTS, checked after the merge.
kw_config() {
	out=$1; shift
	kw_make O=$out "$@"
	frags=""
	for f in ${UNKERNEL_KERNEL_FRAGMENTS}; do frags="$frags ${UNPACKDIR}/config/$f.config"; done
	[ -n "$frags" ] || return 0
	${S}/scripts/kconfig/merge_config.sh -m -O $out $out/.config $frags
	kw_make O=$out olddefconfig
	# Kconfig drops an option whose dependencies are not met without a word.
	bad=$(cat $frags | sed -n 's/^\(CONFIG_[A-Za-z0-9_]*=.*\)/\1/p' | while read l; do
		grep -qxF "$l" $out/.config || echo "$l"; done)
	[ -z "$bad" ] || bbfatal "options of UNKERNEL_KERNEL_FRAGMENTS not in $out/.config:\n$bad"
}

# "1": also build the SMP kernel (kw_smp.config, kwemu with atomics) and
# bundle it as the UP->SMP patch, so `unkernel --cpus N` runs N CPUs.
# ponytail: doubles the kernel compile; "0" for UP only.
UNKERNEL_SMP ?= "1"

do_configure() {
	unset CFLAGS CPPFLAGS CXXFLAGS LDFLAGS
	# The toolchain directory kernel/build.sh makes (REAL_LLVM).
	install -d ${B}/toolchain
	for t in clang ld.lld lld wasm-ld llvm-ar llvm-nm llvm-objcopy llvm-objdump llvm-ranlib llvm-readelf llvm-strip; do
		ln -sf ${UNKERNEL_LLVM}/$t ${B}/toolchain/$t
	done
	kw_config ${B} kw_defconfig
	if [ "${UNKERNEL_SMP}" = 1 ]; then
		install -d ${B}/smp
		kw_config ${B}/smp kw_defconfig kw_smp.config
	fi
}

do_compile() {
	unset CFLAGS CPPFLAGS CXXFLAGS LDFLAGS
	# Both kernels get the same stamps: the bundle requires their banners to
	# differ only in "SMP".
	export KBUILD_BUILD_USER=unkernel KBUILD_BUILD_HOST=unkernel
	export KBUILD_BUILD_TIMESTAMP="$(LC_ALL=C date -u -d @${SOURCE_DATE_EPOCH})"
	# Fixed "#N" (kbuild counts builds per output directory otherwise).
	export KBUILD_BUILD_VERSION=1
	# kwemu, as kernel/build.sh kwemu_obj (with the JIT tier; atomics for SMP).
	export ZIG_GLOBAL_CACHE_DIR=${B}/zig-global-cache ZIG_LOCAL_CACHE_DIR=${B}/zig-cache
	(cd ${UNKERNEL_SRC} && zig build -Dkwemu-jit=true --prefix ${B}/kwemu)
	kw_make vmlinux
	wasm-opt ${B}/vmlinux -g --memory64-lowering --table64-lowering -O2 -o ${B}/vmlinux32.wasm
	smp=""
	if [ "${UNKERNEL_SMP}" = 1 ]; then
		(cd ${UNKERNEL_SRC} && zig build -Dkwemu-jit=true -Dkwemu-atomics=true --prefix ${B}/kwemu-smp)
		kw_make O=${B}/smp KWEMU=${B}/kwemu-smp/lib/libkwemu.a vmlinux
		wasm-opt ${B}/smp/vmlinux -g --memory64-lowering --table64-lowering -O2 -o ${B}/smp/vmlinux32.wasm
		smp="--smp ${B}/smp/vmlinux32.wasm"
	fi
	node ${UNPACKDIR}/tools/rebundle.mjs ${UNKERNEL_SRC}/kernel/tools/bundle.mjs \
		${UNPACKDIR}/unkernel-npm/package/dist/unkernel.wasm ${B}/vmlinux32.wasm -o ${B}/unkernel.wasm $smp
}

do_deploy() {
	install -d ${DEPLOYDIR}/unkernel-kernel
	install -m 0644 ${B}/vmlinux ${DEPLOYDIR}/unkernel-kernel/vmlinux.wasm
	install -m 0644 ${B}/vmlinux32.wasm ${B}/unkernel.wasm ${B}/.config ${DEPLOYDIR}/unkernel-kernel/
	if [ "${UNKERNEL_SMP}" = 1 ]; then
		install -m 0644 ${B}/smp/.config ${DEPLOYDIR}/unkernel-kernel/smp.config
	fi
}
addtask deploy after do_compile before do_build
