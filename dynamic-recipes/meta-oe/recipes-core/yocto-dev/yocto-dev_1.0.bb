SUMMARY = "yocto-build: builds core-image-minimal of the Yocto LTS release in the guest"
DESCRIPTION = "Fetches the layers of the LTS release and builds core-image-minimal for \
               machine unkernel with the Yocto Project's sstate mirror, so that little is compiled."
HOMEPAGE = "https://github.com/thomas-roos/meta-unkernel"
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/MIT;md5=0835ade698e0bcf8506ecda2f7b4f302"

# What this layer has for the machine unkernel. The LTS release takes only these from it.
FILESEXTRAPATHS:prepend := "${THISDIR}/../../../..:"
SRC_URI = "file://yocto-build \
           file://meta-hello \
           file://conf/machine/unkernel.conf \
           file://conf/machine/include/unkernel.inc \
           file://classes/unkernel-image.bbclass \
           file://recipes-core/kw-distro \
           "
S = "${UNPACKDIR}"

inherit allarch

do_install() {
    install -Dm 0755 ${S}/yocto-build ${D}${bindir}/yocto-build
    install -d ${D}${datadir}/yocto-dev
    cp -R --no-dereference --preserve=mode ${S}/conf ${S}/classes ${S}/recipes-core ${D}${datadir}/yocto-dev/
    # The user's home directory gets it from there.
    install -d ${D}${sysconfdir}/skel
    cp -R --no-dereference --preserve=mode ${S}/meta-hello ${D}${sysconfdir}/skel/
}

# What BitBake and OE-Core look for (HOSTTOOLS). packagegroup-self-hosted has much more, and
# servers among it. libgomp: rpm-native needs it from the host. htop and tmux: to look at what
# the build does.
RDEPENDS:${PN} = "bash binutils binutils-symlinks bzip2 ca-certificates chrpath coreutils cpio \
                  cpp cpp-symlinks diffstat diffutils file findutils g++ g++-symlinks gawk gcc \
                  gcc-symlinks git glibc-utils grep gzip htop ldd less libgomp libstdc++-dev lz4 \
                  make patch perl perl-modules procps python3-modules python3-websockets \
                  rpcsvc-proto sed sudo tar tmux util-linux wget which xz zstd"
