# unkernel (pithings/unkernel, branch main): its arch/wasm series, kwemu, the
# guest base and the browser SDK. linux-unkernel and unkernel-web build from
# the same commit: the kernel and the SDK must share KW_ABI_VERSION
# (include/kw_emu.h).
UNKERNEL_SRCREV = "8f736d0607e0cff7534249e721005bab3d466ccf"
SRC_URI += "git://github.com/pithings/unkernel;protocol=https;branch=kwprog;name=unkernel;destsuffix=unkernel"
SRCREV_unkernel = "${UNKERNEL_SRCREV}"
UNKERNEL_SRC = "${UNPACKDIR}/unkernel"

# For a user space in WebAssembly (DISTRO unkernel-wasm): the guest's part, and
# the host's (the web page's).
FILESEXTRAPATHS:prepend := "${THISDIR}/files:"
SRC_URI += "file://0001-kwprog-wip.patch;patchdir=${UNKERNEL_SRC}"
