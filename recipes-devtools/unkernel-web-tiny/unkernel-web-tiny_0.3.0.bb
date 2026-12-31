SUMMARY = "A minimal web page that boots an initramfs image on unkernel"
DESCRIPTION = "As unkernel-web, for DISTRO = \"unkernel-tiny\": only the part of \
unkernel's browser SDK that a terminal needs (files/tiny.ts), minified, with \
this build's kernel and xterm.js. Deployed to ${DEPLOY_DIR_IMAGE}/unkernel-web; \
any static web server will do."
HOMEPAGE = "https://unkernel.dev"
LICENSE = "MIT AND GPL-2.0-only"
LIC_FILES_CHKSUM = "\
    file://${UNKERNEL_SRC}/LICENSE;md5=59530bdf33659b29e73d4adb9f9f6552 \
    file://${UNKERNEL_SRC}/LICENSE-MIT;md5=7e49bcf097ab4ab35219c6cc3bbcac7a \
    file://${UNPACKDIR}/xterm/package/LICENSE;md5=a6f7d231a2745fd8aaa465e2dd7c7c04 \
    file://${UNPACKDIR}/coi/package/LICENSE;md5=ac795127a96b48a3b1fec1ff4e4e6fb7 \
"

require recipes-kernel/linux-unkernel/unkernel-src.inc

XTERM_VERSION = "5.5.0"
XTERM_FIT_VERSION = "0.10.0"
# As in unkernel-web: several CPUs need shared memory.
COI_VERSION = "0.1.7"
# rolldown, the bundler unkernel itself uses, comes with its build tools.
SRC_URI += "\
    npmsw://${THISDIR}/../unkernel-web/files/npm-shrinkwrap.json;dev=1;destsuffix=unkernel \
    https://registry.npmjs.org/@xterm/xterm/-/xterm-${XTERM_VERSION}.tgz;subdir=xterm;name=xterm \
    https://registry.npmjs.org/@xterm/addon-fit/-/addon-fit-${XTERM_FIT_VERSION}.tgz;subdir=xterm-fit;name=fit \
    https://registry.npmjs.org/coi-serviceworker/-/coi-serviceworker-${COI_VERSION}.tgz;subdir=coi;name=coi \
    file://tiny.ts \
    file://index.html \
"
SRC_URI[xterm.sha256sum] = "bd954fa721872170188cc5d7e83e88db3c83c9a18a4e8d24c2783d26491f59d2"
SRC_URI[coi.sha256sum] = "6a546d4748e215220de923cf5dbb887104cec1aa7bb9afc2e925ba376a229616"
SRC_URI[fit.sha256sum] = "917ac44972453d5eed52edc1e50260c76398ce48cf2290c2e60671102bba0b33"

S = "${UNPACKDIR}"

DEPENDS += "nodejs-bin-native"

inherit deploy nopackages
# The kernel comes from this machine's build.
PACKAGE_ARCH = "${MACHINE_ARCH}"

do_configure[noexec] = True

do_compile() {
	cp ${S}/tiny.ts ${UNKERNEL_SRC}/
	cd ${UNKERNEL_SRC} || exit 1
	# The kernel's worker, and the workers it starts, each a file of its own next to it.
	for entry in tiny js/web/web-cpu-entry js/web/web-wasi-entry; do
		node node_modules/rolldown/bin/cli.mjs $entry.ts --platform browser --format esm --minify --file ${B}/web/$(basename $entry).mjs
	done
	mv ${B}/web/tiny.mjs ${B}/web/unkernel.mjs
	sed -i 's#\(web-[a-z]*-entry\)\.ts#\1.mjs#g' ${B}/web/unkernel.mjs
}

do_deploy() {
	d=${DEPLOYDIR}/unkernel-web
	install -d $d/xterm
	sed 's|@MACHINE@|${MACHINE}|' ${S}/index.html > $d/index.html
	install -m 0644 ${B}/web/*.mjs ${S}/coi/package/coi-serviceworker.min.js \
		${DEPLOY_DIR_IMAGE}/unkernel-kernel/unkernel.wasm $d/
	install -m 0644 ${S}/xterm/package/lib/xterm.js ${S}/xterm/package/css/xterm.css \
		${S}/xterm-fit/package/lib/addon-fit.js $d/xterm/
}
do_deploy[depends] += "linux-unkernel:do_deploy"
addtask deploy after do_compile before do_build
