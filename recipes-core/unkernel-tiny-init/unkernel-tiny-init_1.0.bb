SUMMARY = "The files busybox needs to be the whole system"
DESCRIPTION = "An inittab for unkernel's console, a profile, the root user and \
/init, in place of base-files, base-passwd and busybox-inittab."
HOMEPAGE = "https://github.com/thomas-roos/meta-unkernel"
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/MIT;md5=0835ade698e0bcf8506ecda2f7b4f302"

SRC_URI = "file://inittab file://profile"
S = "${UNPACKDIR}"

inherit allarch

UNKERNEL_TINY_HOSTNAME ?= "unkernel"

do_install() {
	install -d ${D}/proc ${D}/sys ${D}/dev ${D}/tmp ${D}/root ${D}${sysconfdir}/profile.d
	install -m 0644 ${S}/inittab ${S}/profile ${D}${sysconfdir}/
	echo 'root::0:0:root:/root:/bin/sh' > ${D}${sysconfdir}/passwd
	echo 'root:x:0:' > ${D}${sysconfdir}/group
	echo '${UNKERNEL_TINY_HOSTNAME}' > ${D}${sysconfdir}/hostname
	# Where the kernel looks by default (rdinit=).
	ln -s sbin/init ${D}/init
}

FILES:${PN} += "/dev /init /proc /root /sys /tmp"
RPROVIDES:${PN} = "busybox-inittab"
RCONFLICTS:${PN} = "base-files base-passwd"
