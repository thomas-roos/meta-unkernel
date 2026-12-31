SUMMARY = "yocto-build: builds a Yocto image in the guest, all of it in WebAssembly"
DESCRIPTION = "What BitBake and OE-Core need from the machine they run on, as WebAssembly \
programs, and yocto-build, which builds with the disk that scripts/yocto-cache.sh makes."
HOMEPAGE = "https://github.com/thomas-roos/meta-unkernel"
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/MIT;md5=0835ade698e0bcf8506ecda2f7b4f302"

SRC_URI = "file://guest \
           file://meta-hello \
           file://no-fakeroot \
           file://python \
           file://yocto-build \
           "
S = "${UNPACKDIR}"

inherit python3-dir

COMPATIBLE_HOST = "wasm32.*-linux"

do_configure[noexec] = True
do_compile[noexec] = True

do_install() {
    install -Dm 0755 ${S}/yocto-build ${D}${bindir}/yocto-build
    install -Dm 0755 ${S}/no-fakeroot ${D}${bindir}/no-fakeroot
    install -Dm 0755 ${S}/python/python3 ${D}${libdir}/yocto-dev/bin/python3
    sed -i 's:@LIBDIR@:${libdir}:' ${D}${libdir}/yocto-dev/bin/python3
    install -Dm 0644 ${S}/python/sitecustomize.py ${D}${libdir}/yocto-dev/python/sitecustomize.py
    install -Dm 0644 ${S}/python/ctypes/__init__.py ${D}${libdir}/yocto-dev/python/ctypes/__init__.py
    # Python looks for it, with a warning at each start if it is missing: no module is a library.
    install -d ${D}${libdir}/${PYTHON_DIR}/lib-dynload
    install -d ${D}${datadir}/yocto-dev
    cp -R --no-dereference --preserve=mode ${S}/guest/. ${D}${datadir}/yocto-dev/
    # The user's home directory gets it from there.
    install -d ${D}${sysconfdir}/skel
    cp -R --no-dereference --preserve=mode ${S}/meta-hello ${D}${sysconfdir}/skel/
}

FILES:${PN} += "${libdir}/${PYTHON_DIR}/lib-dynload"

# What BitBake and OE-Core look for (HOSTTOOLS), and what native recipes would have for packages
# and images. htop and tmux: to look at what the build does.
RDEPENDS:${PN} = "bash bzip2 coreutils cpio diffstat diffutils erofs-utils file findutils gawk git \
                  grep gzip htop kmod less lz4 make opkg opkg-utils patch perl perl-modules procps \
                  python3-modules python3-websockets sed shadow tar tmux update-rc.d util-linux \
                  wasm-clang wget which xz zstd"
