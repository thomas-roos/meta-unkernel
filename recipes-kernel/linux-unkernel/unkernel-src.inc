# unkernel (pithings/unkernel, branch main): its arch/wasm series, kwemu, the
# guest base and the browser SDK. linux-unkernel and unkernel-web build from
# the same commit: the kernel and the SDK must share KW_ABI_VERSION
# (include/kw_emu.h).
UNKERNEL_SRCREV = "9778918b710f532ae86d45bea5eb0da45ffb9049"
SRC_URI += "git://github.com/pithings/unkernel;protocol=https;branch=main;name=unkernel;destsuffix=unkernel"
SRCREV_unkernel = "${UNKERNEL_SRCREV}"
UNKERNEL_SRC = "${UNPACKDIR}/unkernel"

# For a user space in WebAssembly (DISTRO unkernel-wasm): the guest's part, and
# the host's (the web page's).
FILESEXTRAPATHS:prepend := "${THISDIR}/files:"
SRC_URI += "file://0001-guest-let-a-WebAssembly-program-be-the-whole-user-sp.patch;patchdir=${UNKERNEL_SRC} \
            file://0002-js-wasi-keep-the-worker-of-a-program-that-called-exe.patch;patchdir=${UNKERNEL_SRC} \
            file://0003-wasi-requests-through-shared-memory.patch;patchdir=${UNKERNEL_SRC}"
