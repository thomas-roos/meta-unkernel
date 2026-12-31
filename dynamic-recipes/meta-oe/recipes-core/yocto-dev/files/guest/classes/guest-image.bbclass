# opkg makes its temporary directories in this one.
do_rootfs[cleandirs] += "${T}/ipktemp"

# extrausers.bbclass calls pseudo there.
do_rootfs[prefuncs] += "guest_no_pseudo"
guest_no_pseudo() {
    install -d ${STAGING_DIR_NATIVE}${bindir}
    ln -sf /usr/bin/no-fakeroot ${STAGING_DIR_NATIVE}${bindir}/pseudo
}
