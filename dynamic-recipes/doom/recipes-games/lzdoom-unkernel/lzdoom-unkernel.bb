SUMMARY = "LZDoom in WebAssembly on unkernel: display, input and a login hint"
DESCRIPTION = "Starts lzdoom (meta-doom) with Freedoom, its software renderer and \
SDL2's evdev driver, which shows the picture on /dev/fb0."
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/MIT;md5=0835ade698e0bcf8506ecda2f7b4f302"

inherit allarch

do_install() {
    install -d ${D}${bindir} ${D}${sysconfdir}/profile.d
    cat > ${D}${bindir}/doom <<'SCRIPT'
#!/bin/sh
export SDL_VIDEODRIVER=evdev SDL_RENDER_DRIVER=software
export SDL_EVDEV_DEVICES=2:/dev/input/event0,1:/dev/input/event1
if [ ! -c /dev/fb0 ]; then
    echo "doom: no display (the page's Display option, or --display=640x400 for the CLI)" >&2
    exit 1
fi
# The size is right only while something has the display open.
IFS=, read -r w h < /sys/class/graphics/fb0/virtual_size 3< /dev/fb0
exec lzdoom -iwad ${datadir}/games/doom/freedoom1.wad -width "$w" -height "$h" \
    +vid_renderer 0 +fullscreen 1 "$@"
SCRIPT
    chmod 0755 ${D}${bindir}/doom
    echo 'echo "Run doom to play Freedoom (WASD moves, the mouse turns and fires, Space opens, Esc for the menu)."' \
        > ${D}${sysconfdir}/profile.d/doom.sh
}

RDEPENDS:${PN} = "freedoom lzdoom"
