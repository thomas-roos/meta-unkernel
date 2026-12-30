SUMMARY = "A web page that boots this build's image on unkernel, in the browser"
DESCRIPTION = "unkernel's browser SDK (built from its git tree, as its npm \
package) and this \
layer's kernel (UNKERNEL_WEB_KERNEL) with xterm.js and a page that boots the \
image next to it. The page \
is deployed to ${DEPLOY_DIR_IMAGE}/unkernel-web; serve that directory and the \
image with HTTP Range support (GitHub Pages does)."
HOMEPAGE = "https://unkernel.dev"
LICENSE = "MIT AND GPL-2.0-only"
LIC_FILES_CHKSUM = "\
    file://${UNKERNEL_SRC}/LICENSE;md5=59530bdf33659b29e73d4adb9f9f6552 \
    file://${UNKERNEL_SRC}/LICENSE-MIT;md5=7e49bcf097ab4ab35219c6cc3bbcac7a \
    file://${UNPACKDIR}/xterm/package/LICENSE;md5=a6f7d231a2745fd8aaa465e2dd7c7c04 \
    file://${UNPACKDIR}/coi/package/LICENSE;md5=ac795127a96b48a3b1fec1ff4e4e6fb7 \
"

require recipes-kernel/linux-unkernel/unkernel-src.inc
# PV: package.json's version at UNKERNEL_SRCREV.

# The SDK's build tools (obuild and what it needs, from unkernel's
# pnpm-lock.yaml at UNKERNEL_SRCREV, linux-x64 binaries only) as an npm
# shrinkwrap, which the npmsw fetcher fetches with their checksums.
SRC_URI += "npmsw://${THISDIR}/files/npm-shrinkwrap.json;dev=1;destsuffix=unkernel"

# The GL renderer (virgl.mjs, virgl.wasm: gl/wasm/build.sh, which needs
# emscripten) and guest Vulkan's translator (kwvk-naga.wasm: vk/naga, which
# needs cargo for wasm32) from the 0.3.0 release: vk/ has not changed
# since, gl/ has one virglrenderer fix more (TXF swizzles, unkernel#372).
# Its unkernel.wasm only stands in for the kernel at build time (do_deploy
# puts UNKERNEL_WEB_KERNEL's in its place).
UNKERNEL_RELEASE = "0.3.0-261211-8c60aa6"
XTERM_VERSION = "5.5.0"
XTERM_FIT_VERSION = "0.10.0"
# Cross-origin isolation (COOP/COEP) from a service worker, for SMP: more
# than one CPU needs SharedArrayBuffer, which plain servers and GitHub Pages
# do not enable.
COI_VERSION = "0.1.7"
SRC_URI += "\
    https://registry.npmjs.org/unkernel/-/unkernel-${UNKERNEL_RELEASE}.tgz;subdir=unkernel-release;name=release \
    https://registry.npmjs.org/@xterm/xterm/-/xterm-${XTERM_VERSION}.tgz;subdir=xterm;name=xterm \
    https://registry.npmjs.org/@xterm/addon-fit/-/addon-fit-${XTERM_FIT_VERSION}.tgz;subdir=xterm-fit;name=fit \
    https://registry.npmjs.org/coi-serviceworker/-/coi-serviceworker-${COI_VERSION}.tgz;subdir=coi;name=coi \
    file://index.html \
    file://0001-js-Ask-again-when-a-Range-request-gets-the-whole-file.patch;patchdir=${UNKERNEL_SRC} \
"
SRC_URI[release.sha256sum] = "8171889657a74a951d824f1bc9ab8b0347b3f124aa313a3cf4f6acd64ec75a74"
SRC_URI[xterm.sha256sum] = "bd954fa721872170188cc5d7e83e88db3c83c9a18a4e8d24c2783d26491f59d2"
SRC_URI[coi.sha256sum] = "6a546d4748e215220de923cf5dbb887104cec1aa7bb9afc2e925ba376a229616"
SRC_URI[fit.sha256sum] = "917ac44972453d5eed52edc1e50260c76398ce48cf2290c2e60671102bba0b33"

S = "${UNPACKDIR}"

inherit deploy nopackages
# The kernel comes from this machine's build.
PACKAGE_ARCH = "${MACHINE_ARCH}"

# The recipe whose deployed unkernel-kernel/unkernel.wasm is the page's
# kernel; it must come from UNKERNEL_SRCREV. Empty keeps the 0.3.0 release's,
# which does not match this SDK.
UNKERNEL_WEB_KERNEL ?= "linux-unkernel"
do_deploy[depends] += "${@'${UNKERNEL_WEB_KERNEL}:do_deploy' if d.getVar('UNKERNEL_WEB_KERNEL') else ''}"

# The page's default Wisp server for the guest's network (its Network field;
# ?wisp= overrides it), e.g. your Cloudflare Worker (scripts/wisp-worker.js):
#   UNKERNEL_WEB_WISP = "wss://<worker>.<account>.workers.dev/"
# Empty: no network unless the field is filled in.
UNKERNEL_WEB_WISP ?= "wss://wisp.pi0.io:6680/"

DEPENDS += "nodejs-bin-native"
do_configure[noexec] = True

# pnpm build (build.config.ts), without pnpm.
do_compile() {
	r=${UNPACKDIR}/unkernel-release/package/dist
	cd ${UNKERNEL_SRC}
	UNKERNEL_BUNDLE=$r/unkernel.wasm UNKERNEL_GL=$r UNKERNEL_VK=$r/kwvk-naga.wasm \
		node node_modules/obuild/dist/cli.mjs
}

do_deploy() {
	d=${DEPLOYDIR}/unkernel-web
	install -d $d/unkernel $d/xterm
	cp -r ${UNKERNEL_SRC}/dist/. $d/unkernel/
	install -m 0644 ${S}/xterm/package/lib/xterm.js ${S}/xterm/package/css/xterm.css \
		${S}/xterm-fit/package/lib/addon-fit.js $d/xterm/
	install -m 0644 ${S}/coi/package/coi-serviceworker.min.js $d/
	sed -e 's|@UNKERNEL_WEB_WISP@|${UNKERNEL_WEB_WISP}|' -e 's|@MACHINE@|${MACHINE}|' ${S}/index.html > $d/index.html
	if [ -n "${UNKERNEL_WEB_KERNEL}" ]; then
		install -m 0644 ${DEPLOY_DIR_IMAGE}/unkernel-kernel/unkernel.wasm $d/unkernel/unkernel.wasm
	fi
}
addtask deploy after do_compile before do_build
