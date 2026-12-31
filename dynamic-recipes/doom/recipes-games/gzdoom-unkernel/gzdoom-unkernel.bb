SUMMARY = "GZDoom on unkernel: GLES by default, and a login hint"
DESCRIPTION = "Makes gzdoom (meta-doom) use its GLES backend, the one unkernel's \
GL (virgl on the page's WebGL2) can run, and tells the user at login how to play."
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/MIT;md5=0835ade698e0bcf8506ecda2f7b4f302"

inherit allarch
RDEPENDS:${PN} = "gzdoom"

do_install() {
    install -d ${D}${sysconfdir}/profile.d
    cat > ${D}${sysconfdir}/profile.d/gzdoom.sh <<'HINT'
# GZDoom's default backend wants desktop GL 3.3; unkernel's GL gives GLES 3.0.
# Without -iwad it first asks for the game in a picker (Enter starts Freedoom).
# Without udev SDL finds neither the display's driver nor the input by itself.
if [ ! -d /run/udev ]; then
    export SDL_VIDEODRIVER=KMSDRM SDL_EVDEV_DEVICES=2:/dev/input/event0,1:/dev/input/event1
fi
alias gzdoom='gzdoom +vid_preferbackend 2 -iwad /usr/share/games/doom/freedoom1.wad'
if [ -e /dev/dri/card0 ]; then
    echo "Run gzdoom to play Freedoom in GL at the display's resolution (arrows move, Ctrl fires, Space opens, Esc for the menu)."
else
    echo "GZDoom is installed: boot with the page's GL option to play it."
fi
HINT
}
