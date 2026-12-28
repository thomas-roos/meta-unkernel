SUMMARY = "Weston on unkernel: no virtual terminal, and a socket for the user"
DESCRIPTION = "Drop-ins for weston-init's units: unkernel's kernel has no virtual \
terminals, and Weston can only start where there is a GPU. Any user may connect, as \
the login user has passwordless sudo anyway."
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/MIT;md5=0835ade698e0bcf8506ecda2f7b4f302"

inherit allarch features_check
REQUIRED_DISTRO_FEATURES = "systemd wayland"

do_install() {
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
    install -d ${D}${sysconfdir}/profile.d
    cat > ${D}${sysconfdir}/profile.d/weston-unkernel.sh <<'HINT'
if [ -e /dev/dri/card0 ]; then
    export WAYLAND_DISPLAY=${WAYLAND_DISPLAY:-/run/wayland-0}
    echo "Weston runs on the display: try weston-terminal or weston-simple-egl."
else
    echo "Weston is installed: boot with the page's GL option to use it."
fi
HINT
}

FILES:${PN} += "${systemd_system_unitdir}"
RDEPENDS:${PN} = "weston-init"
