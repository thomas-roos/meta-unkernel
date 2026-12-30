SUMMARY = "Python in WebAssembly for BitBake in the guest"
DESCRIPTION = "BitBake parses many times faster with it than with the image's own Python, whose \
               aarch64 code unkernel has to translate."
HOMEPAGE = "https://github.com/thomas-roos/meta-unkernel"
LICENSE = "MIT AND PSF-2.0"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/MIT;md5=0835ade698e0bcf8506ecda2f7b4f302 \
                    file://${COMMON_LICENSE_DIR}/PSF-2.0;md5=76c1502273262a5ebefb50dfb20d7c4f"

SRC_URI = "file://python/python3 \
           file://python/sitecustomize.py \
           file://python/ctypes/__init__.py \
           "
S = "${UNPACKDIR}"

python () {
    if "unkernel-wasm32" not in (d.getVar("BBMULTICONFIG") or "").split():
        raise bb.parse.SkipRecipe("needs the multiconfig unkernel-wasm32 (fragment unkernel/yocto-dev)")
}

# From the other configuration of this build, conf/multiconfig/unkernel-wasm32.conf.
WASM_DEPLOY_DIR = "${TOPDIR}/tmp-wasm32/deploy/images/unkernel-wasm32"
do_install[mcdepends] = "mc::unkernel-wasm32:unkernel-image-python:do_image_complete"
do_install[depends] += "zstd-native:do_populate_sysroot"

do_install() {
    install -d ${D}${libdir}/yocto-dev/wasm
    tar -C ${D}${libdir}/yocto-dev/wasm --no-same-owner --zstd \
        -xf ${WASM_DEPLOY_DIR}/unkernel-image-python-unkernel-wasm32.rootfs.tar.zst ./usr/bin ./usr/lib
    # Python looks for this one, and warns: there are no loadable modules.
    for d in ${D}${libdir}/yocto-dev/wasm/usr/lib/python3.*; do install -d "$d/lib-dynload"; done
    install -Dm 0755 ${S}/python/python3 ${D}${libdir}/yocto-dev/bin/python3
    sed -i 's:@LIBDIR@:${libdir}:' ${D}${libdir}/yocto-dev/bin/python3
    install -Dm 0644 ${S}/python/sitecustomize.py ${D}${libdir}/yocto-dev/python/sitecustomize.py
    install -Dm 0644 ${S}/python/ctypes/__init__.py ${D}${libdir}/yocto-dev/python/ctypes/__init__.py
}

FILES:${PN} += "${libdir}/yocto-dev"
# Its files and those of the image's own Python: no dependencies from them.
SKIP_FILEDEPS = "1"
# Under pseudo, a library for aarch64 programs.
RDEPENDS:${PN} = "python3-core"
