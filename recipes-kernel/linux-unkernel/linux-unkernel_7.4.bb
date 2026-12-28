SUMMARY = "unkernel's Linux kernel (WebAssembly)"
DESCRIPTION = "Linux ${PV} with unkernel's arch/wasm patches, configured \
with kw_defconfig plus the fragments in UNKERNEL_KERNEL_FRAGMENTS, linked \
with kwemu (unkernel's aarch64 user mode). Deploys vmlinux.wasm (wasm64), vmlinux32.wasm (32-bit memory) and \
unkernel.wasm: vmlinux32.wasm bundled with unkernel's base initramfs and \
data disk template (built here from the same tree), which boots with \
`npx unkernel unkernel.wasm`."
HOMEPAGE = "https://github.com/pithings/unkernel"
LICENSE = "GPL-2.0-only AND MIT"
LIC_FILES_CHKSUM = "file://COPYING;md5=6bc538ed5bd9a7fc9398086aedcd7e46"

require unkernel-src.inc

# unkernel's kernel/build.sh LINUX_BASE is the v7.4 tag; its arch/wasm
# series applies on top (unkernel_kernel_patches).
SRC_URI += "\
    https://cdn.kernel.org/pub/linux/kernel/v7.x/linux-${PV}.tar.xz;name=linux \
    ${BUSYBOX_STATIC_URL};name=busybox;unpack=0 \
    file://config \
    file://0002-wasm-kwprog-programs-for-Linux.patch \
"
SRC_URI[linux.sha256sum] = "59e4a4492710120c2bbbb4308a230137d40e5c3addfda656ef443153f02c5db6"
# The base initramfs's busybox: guest/base/pins.sh at UNKERNEL_SRCREV (its
# build finds it in vendor/downloads and fetches nothing).
BUSYBOX_STATIC_APK = "busybox-static-1.37.0-r35.apk"
BUSYBOX_STATIC_URL = "https://dl-cdn.alpinelinux.org/alpine/v3.24/main/aarch64/${BUSYBOX_STATIC_APK}"
SRC_URI[busybox.sha256sum] = "dccb891593802ade9f50584c5f88f1e7f3899e34bb13b4c5d9c56ee37441b0f8"

S = "${UNPACKDIR}/linux-${PV}"
B = "${WORKDIR}/build"

# The config to start from.
UNKERNEL_DEFCONFIG ?= "kw_defconfig"
# Config fragments (files/config/<name>.config, e.g. from a bbappend),
# merged after UNKERNEL_DEFCONFIG. Empty: upstream's config as it is.
UNKERNEL_KERNEL_FRAGMENTS ??= ""
# Extra make arguments for the kernel build (e.g. PAHOLE=).
UNKERNEL_MAKE_ARGS ??= ""
# kwemu's build options: the JIT tier; e.g. -Dlib-optimize=ReleaseSmall.
UNKERNEL_KWEMU_ARGS ?= "-Dkwemu-jit=true"
# wasm-opt's: -g keeps the function names (for profiles and traces).
UNKERNEL_WASM_OPT ?= "-g -O2"
# "0": no base initramfs or data disk in unkernel.wasm: it is the kernel
# alone, for images that are an initramfs themselves.
UNKERNEL_BASE ?= "1"

DEPENDS += "unkernel-llvm-native zig-bin-native nodejs-bin-native binaryen-bin-native \
           bc-native bison-native flex-native openssl-native elfutils-native zlib-native \
           e2fsprogs-native"
# nooelint: oelint.vars.valuequoted - bitbake master reads it as a boolean
INHIBIT_DEFAULT_DEPS = True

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
	kw_config ${B} ${UNKERNEL_DEFCONFIG}
	if [ "${UNKERNEL_SMP}" = 1 ]; then
		install -d ${B}/smp
		kw_config ${B}/smp ${UNKERNEL_DEFCONFIG} kw_smp.config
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
	(cd ${UNKERNEL_SRC} && zig build ${UNKERNEL_KWEMU_ARGS} --prefix ${B}/kwemu)
	kw_make vmlinux
	wasm-opt ${B}/vmlinux --memory64-lowering --table64-lowering ${UNKERNEL_WASM_OPT} -o ${B}/vmlinux32.wasm
	smp=""
	if [ "${UNKERNEL_SMP}" = 1 ]; then
		(cd ${UNKERNEL_SRC} && zig build ${UNKERNEL_KWEMU_ARGS} -Dkwemu-atomics=true --prefix ${B}/kwemu-smp)
		kw_make O=${B}/smp KWEMU=${B}/kwemu-smp/lib/libkwemu.a vmlinux
		wasm-opt ${B}/smp/vmlinux --memory64-lowering --table64-lowering ${UNKERNEL_WASM_OPT} -o ${B}/smp/vmlinux32.wasm
		smp="--smp ${B}/smp/vmlinux32.wasm --smp-patch ${B}/smp/up.kwpatch"
	fi
	if [ "${UNKERNEL_BASE}" != 1 ]; then
		cp ${B}/vmlinux32.wasm ${B}/unkernel.wasm
		return
	fi
	# kernel/build.sh datadisk and base, then its bundle_base. The base
	# initramfs without the kernel tests and the Debian guest's Vulkan and
	# VA drivers (KW_RELEASE=1, KW_VK=0, KW_VA=0), which these images do not
	# use; the guest tools are built with zig for aarch64-linux-musl.
	install -D -m 0644 ${UNPACKDIR}/${BUSYBOX_STATIC_APK} ${UNKERNEL_SRC}/vendor/downloads/${BUSYBOX_STATIC_APK}
	JOBS=1 KW_BUILD=${B}/kw ${UNKERNEL_SRC}/kernel/build.sh datadisk
	KW_BUILD=${B}/kw KW_RELEASE=1 KW_VK=0 KW_VA=0 ${UNKERNEL_SRC}/guest/base/build.sh
	node ${UNKERNEL_SRC}/kernel/tools/bundle.mjs ${B}/vmlinux32.wasm ${B}/kw/initramfs/base.cpio \
		-o ${B}/unkernel.wasm --cmdline "console=hvc0 rdinit=/init" --no-gzip \
		--datadisk ${B}/kw/disk/kwdata.kwsparse.gz $smp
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
