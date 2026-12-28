SUMMARY = "Glue for booting a Yocto image under unkernel"
DESCRIPTION = "Boot glue that runs unkernel's kw layer (rc, welcome, net) and \
kwbox on the console: systemd units when DISTRO_FEATURES has systemd (poky-altcfg), \
inittab entries with sysvinit. Also the kw-distro name and a 'user' account with sudo. \
kwbox and /usr/lib/kw come from unkernel's base layer at boot and must not be in the image."
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/MIT;md5=0835ade698e0bcf8506ecda2f7b4f302"

SRC_URI = "file://inittab-kw file://inittab-kw-busybox file://kw-sudoers \
           file://kw-boot.service file://kw-console.service file://kw-serve.service"
S = "${UNPACKDIR}"

# busybox init's inittab names a terminal where sysvinit's has an id.
KW_INITTAB = "${@'inittab-kw-busybox' if d.getVar('VIRTUAL-RUNTIME_init_manager') == 'busybox' else 'inittab-kw'}"

inherit allarch systemd

SYSTEMD_SERVICE:${PN} = "kw-boot.service kw-console.service kw-serve.service"

do_install() {
	install -Dm0644 ${S}/${KW_INITTAB} ${D}${datadir}/kw-distro/inittab-kw
	# 0750, as sudo-lib has it: rpm refuses a directory two packages own with different modes.
	install -d -m 0750 ${D}${sysconfdir}/sudoers.d
	install -m 0440 ${S}/kw-sudoers ${D}${sysconfdir}/sudoers.d/kw-user
	install -d ${D}${libdir}
	echo yocto > ${D}${libdir}/kw-distro
	if ${@bb.utils.contains('DISTRO_FEATURES', 'systemd', 'true', 'false', d)}; then
		for unit in kw-boot kw-console kw-serve; do
			install -Dm0644 ${S}/${unit}.service ${D}${systemd_unitdir}/system/${unit}.service
		done
		# kw-console owns hvc0: no systemd getty on it (the generator adds one
		# for every console), they would fight over the terminal.
		install -d ${D}${sysconfdir}/systemd/system
		ln -sf /dev/null ${D}${sysconfdir}/systemd/system/serial-getty@hvc0.service
		# The clock comes from the browser (no RTC, no drift), and NTP is UDP,
		# which Wisp servers may not carry: no time sync.
		ln -sf /dev/null ${D}${sysconfdir}/systemd/system/systemd-timesyncd.service
	fi
}

# Append the kw entries to init's inittab in the image (the file belongs to
# sysvinit-inittab or busybox-inittab, so do it at rootfs time rather than in a second package).
pkg_postinst:${PN}() {
	if [ -e $D${sysconfdir}/inittab ]; then
		grep -q kwbox $D${sysconfdir}/inittab || cat $D${datadir}/kw-distro/inittab-kw >> $D${sysconfdir}/inittab
	fi
}

FILES:${PN} = "${datadir}/kw-distro ${sysconfdir}/sudoers.d/kw-user ${libdir}/kw-distro ${systemd_unitdir}/system \
               ${sysconfdir}/systemd/system"
RDEPENDS:${PN} = "os-release sudo"
RDEPENDS:${PN} += "${@{'systemd': '', 'busybox': 'busybox-inittab'}.get(d.getVar('VIRTUAL-RUNTIME_init_manager'), 'sysvinit-inittab')}"
