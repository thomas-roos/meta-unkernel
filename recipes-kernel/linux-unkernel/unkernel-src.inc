# unkernel (pithings/unkernel, branch main): its arch/wasm series, kwemu, the
# guest base and the browser SDK. linux-unkernel and unkernel-web build from
# the same commit: the kernel and the SDK must share KW_ABI_VERSION
# (include/kw_emu.h).
UNKERNEL_SRCREV = "6656134b9603cf751c86b6a0600d6df9b8149af8"
SRC_URI += "git://github.com/pithings/unkernel;protocol=https;branch=kwprog;name=unkernel;destsuffix=unkernel"
SRCREV_unkernel = "${UNKERNEL_SRCREV}"
UNKERNEL_SRC = "${UNPACKDIR}/unkernel"

# For a user space in WebAssembly (DISTRO unkernel-wasm): the guest's part, and
# the host's (the web page's).
FILESEXTRAPATHS:prepend := "${THISDIR}/files:"
SRC_URI += "file://0001-kwprog-wip.patch;patchdir=${UNKERNEL_SRC} \
            file://0003-kwprog-keep-more-workers-and-compiled-modules.patch;patchdir=${UNKERNEL_SRC} \
            file://0005-js-look-for-a-program-s-next-call-on-every-host.patch;patchdir=${UNKERNEL_SRC} \
            file://0008-js-run-a-program-s-system-calls-in-its-own-thread.patch;patchdir=${UNKERNEL_SRC} \
            file://0010-js-give-a-program-the-guest-s-memory-if-it-asks.patch;patchdir=${UNKERNEL_SRC} \
            file://0016-js-have-V8-give-back-ended-programs-memories.patch;patchdir=${UNKERNEL_SRC} \
            "
