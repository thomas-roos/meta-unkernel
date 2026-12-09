SUMMARY = "A web page that boots this build's image on unkernel, in the browser"
DESCRIPTION = "unkernel's browser SDK (from its npm package) and this \
layer's kernel (UNKERNEL_WEB_KERNEL) with xterm.js and a page that boots the \
image next to it. The page \
is deployed to ${DEPLOY_DIR_IMAGE}/unkernel-web; serve that directory and the \
image with HTTP Range support (GitHub Pages does)."
HOMEPAGE = "https://unkernel.dev"
LICENSE = "MIT & GPL-2.0-only"
LIC_FILES_CHKSUM = "\
    file://${UNPACKDIR}/unkernel/package/LICENSE;md5=59530bdf33659b29e73d4adb9f9f6552 \
    file://${UNPACKDIR}/unkernel/package/LICENSE-MIT;md5=7e49bcf097ab4ab35219c6cc3bbcac7a \
    file://${UNPACKDIR}/xterm/package/LICENSE;md5=a6f7d231a2745fd8aaa465e2dd7c7c04 \
    file://${UNPACKDIR}/coi/package/LICENSE;md5=ac795127a96b48a3b1fec1ff4e4e6fb7 \
"

# npm versions carry a build stamp after the release.
UNKERNEL_VERSION = "${PV}-261208-e33fa0c"
XTERM_VERSION = "5.5.0"
XTERM_FIT_VERSION = "0.10.0"
# Cross-origin isolation (COOP/COEP) from a service worker, for SMP: more
# than one CPU needs SharedArrayBuffer, which plain servers and GitHub Pages
# do not enable.
COI_VERSION = "0.1.7"
SRC_URI = "\
    https://registry.npmjs.org/unkernel/-/unkernel-${UNKERNEL_VERSION}.tgz;subdir=unkernel;name=unkernel \
    https://registry.npmjs.org/@xterm/xterm/-/xterm-${XTERM_VERSION}.tgz;subdir=xterm;name=xterm \
    https://registry.npmjs.org/@xterm/addon-fit/-/addon-fit-${XTERM_FIT_VERSION}.tgz;subdir=xterm-fit;name=fit \
    https://registry.npmjs.org/coi-serviceworker/-/coi-serviceworker-${COI_VERSION}.tgz;subdir=coi;name=coi \
    file://index.html \
"
SRC_URI[unkernel.sha256sum] = "0b150f2c66cba963174b7a90ff82a08b4a1e536b022313e19a893f5f78a24926"
SRC_URI[xterm.sha256sum] = "bd954fa721872170188cc5d7e83e88db3c83c9a18a4e8d24c2783d26491f59d2"
SRC_URI[coi.sha256sum] = "6a546d4748e215220de923cf5dbb887104cec1aa7bb9afc2e925ba376a229616"
SRC_URI[fit.sha256sum] = "917ac44972453d5eed52edc1e50260c76398ce48cf2290c2e60671102bba0b33"

S = "${UNPACKDIR}"

inherit deploy nopackages
# The kernel comes from this machine's build.
PACKAGE_ARCH = "${MACHINE_ARCH}"

# The recipe whose deployed unkernel-kernel/unkernel.wasm replaces the npm
# package's kernel in the page; empty keeps unkernel's released kernel.
UNKERNEL_WEB_KERNEL ?= "linux-unkernel"
do_deploy[depends] += "${@'${UNKERNEL_WEB_KERNEL}:do_deploy' if d.getVar('UNKERNEL_WEB_KERNEL') else ''}"

# The page's default Wisp server for the guest's network (its Network field;
# ?wisp= overrides it), e.g. your Cloudflare Worker (scripts/wisp-worker.js):
#   UNKERNEL_WEB_WISP = "wss://<worker>.<account>.workers.dev/"
# Empty: no network unless the field is filled in.
UNKERNEL_WEB_WISP ?= "wss://wisp.pi0.io:6680/"

do_configure[noexec] = "1"
do_compile[noexec] = "1"

do_deploy() {
	d=${DEPLOYDIR}/unkernel-web
	install -d $d/unkernel $d/xterm
	cp -r ${S}/unkernel/package/dist/. $d/unkernel/
	install -m 0644 ${S}/xterm/package/lib/xterm.js ${S}/xterm/package/css/xterm.css \
		${S}/xterm-fit/package/lib/addon-fit.js $d/xterm/
	install -m 0644 ${S}/coi/package/coi-serviceworker.min.js $d/
	sed 's|@UNKERNEL_WEB_WISP@|${UNKERNEL_WEB_WISP}|' ${S}/index.html > $d/index.html
	if [ -n "${UNKERNEL_WEB_KERNEL}" ]; then
		install -m 0644 ${DEPLOY_DIR_IMAGE}/unkernel-kernel/unkernel.wasm $d/unkernel/unkernel.wasm
	fi
}
addtask deploy after do_unpack before do_build
