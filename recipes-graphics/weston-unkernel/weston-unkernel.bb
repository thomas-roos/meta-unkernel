SUMMARY = "Weston on unkernel: no virtual terminal, and a socket for the user"
DESCRIPTION = "With systemd drop-ins for weston-init's units, else a start script: unkernel's kernel has no virtual \
terminals, and Weston can only start where there is a GPU. Any user may connect, as \
the login user has passwordless sudo anyway."
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/MIT;md5=0835ade698e0bcf8506ecda2f7b4f302"

inherit allarch features_check
REQUIRED_DISTRO_FEATURES = "wayland"

SYSTEMD = "${@bb.utils.contains('DISTRO_FEATURES', 'systemd', 'true', 'false', d)}"

install_units() {
    install -d ${D}${systemd_system_unitdir}/weston.service.d ${D}${systemd_system_unitdir}/weston.socket.d
    cat > ${D}${systemd_system_unitdir}/weston.service.d/unkernel.conf <<'UNIT'
[Unit]
ConditionPathExists=
ConditionPathExists=/dev/dri/card0

[Service]
TTYPath=
TTYReset=no
TTYVHangup=no
TTYVTDisallocate=no
StandardInput=null
UtmpIdentifier=
UNIT
    printf '[Socket]\nSocketMode=0777\n' > ${D}${systemd_system_unitdir}/weston.socket.d/unkernel.conf
    # Without this seatd wants a virtual terminal, and Weston finds "no drm device".
    install -d ${D}${systemd_system_unitdir}/seatd.service.d
    printf '[Service]\nEnvironment=SEATD_VTBOUND=0\n' > ${D}${systemd_system_unitdir}/seatd.service.d/unkernel.conf
}

install_script() {
    install -d ${D}${sysconfdir}/init.d ${D}${sysconfdir}/rc5.d
    cat > ${D}${sysconfdir}/init.d/weston-unkernel <<'SCRIPT'
#!/bin/sh
# udev, seatd and Weston, for BusyBox's init.
[ "$1" = start ] && [ -c /dev/dri/card0 ] || exit 0
mkdir -p /run/udev
/sbin/udevd --daemon
udevadm trigger --action=add
udevadm settle -t 5
# The virtual GPU's first feature is GL. Without it Weston would draw with Mesa in software, which is slower.
case $(cat /sys/class/drm/card0/device/virtio*/features) in
1*) renderer=gl ;;
*) renderer=pixman ;;
esac
# Without SEATD_VTBOUND seatd wants a virtual terminal.
SEATD_VTBOUND=0 seatd -g seat > /run/seatd.log 2>&1 &
mkdir -p /run/weston
chown weston:weston /run/weston
# umask: any user may connect, as the login user has root's rights anyway.
su weston -c "umask 0; cd; XDG_RUNTIME_DIR=/run/weston exec weston --backend=drm --renderer=$renderer \
    --socket=wayland-0 --log=/run/weston/log" > /dev/null 2>&1 &
SCRIPT
    chmod 0755 ${D}${sysconfdir}/init.d/weston-unkernel
    # The distro has no sysvinit, so update-rc.d.bbclass does nothing.
    ln -s ../init.d/weston-unkernel ${D}${sysconfdir}/rc5.d/S20weston-unkernel
}

do_install() {
    if ${SYSTEMD}; then
        install_units
        socket=/run/wayland-0
    else
        install_script
        socket=/run/weston/wayland-0
    fi
    install -d ${D}${sysconfdir}/profile.d
    cat > ${D}${sysconfdir}/profile.d/weston-unkernel.sh <<'HINT'
if [ -e /dev/dri/card0 ]; then
    export WAYLAND_DISPLAY=${WAYLAND_DISPLAY:-SOCKET}
    echo "Weston runs on the display: try weston-terminal or weston-simple-egl."
else
    echo "Weston is installed: boot with the page's GL option to use it."
fi
HINT
    sed -i "s,SOCKET,$socket," ${D}${sysconfdir}/profile.d/weston-unkernel.sh
}

FILES:${PN} += "${systemd_system_unitdir}"
RDEPENDS:${PN} = "weston-init ${@'' if d.getVar('SYSTEMD') == 'true' else 'eudev seatd'}"
