# unkernel (pithings/unkernel, branch main): its arch/wasm series, kwemu, the
# guest base and the browser SDK. linux-unkernel and unkernel-web build from
# the same commit: the kernel and the SDK must share KW_ABI_VERSION
# (include/kw_emu.h).
UNKERNEL_SRCREV = "d0f920f51d53ddb9bcccfd9b89d6cdf4a4987b47"
SRC_URI += "git://github.com/pithings/unkernel;protocol=https;branch=main;name=unkernel;destsuffix=unkernel"
SRCREV_unkernel = "${UNKERNEL_SRCREV}"
UNKERNEL_SRC = "${UNPACKDIR}/unkernel"
