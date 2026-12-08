SUMMARY = "Glimmer Meadow: unkernel's small game on the display (fbdev, evdev, ALSA)"
DESCRIPTION = "A game and self-test for unkernel's framebuffer (/dev/fb0, kwfb), \
evdev keyboard and mouse (kwinput) and sound card (kwsnd), from unkernel's \
guest programs. Needs a display: the page's, or the CLI's --display."
HOMEPAGE = "https://github.com/pithings/unkernel"
LICENSE = "GPL-2.0-or-later"
LIC_FILES_CHKSUM = "file://LICENSE;md5=59530bdf33659b29e73d4adb9f9f6552"

# The unkernel commit linux-unkernel builds.
SRC_URI = "git://github.com/pithings/unkernel;protocol=https;branch=main"
SRCREV = "e33fa0cd7c874eda0f3d586eb58832b14ccea7b1"
PV = "0.3.0+git"

COMPATIBLE_MACHINE = "^unkernel$"

do_compile() {
    ${CC} ${CFLAGS} ${LDFLAGS} -o glimmer ${S}/guest/src/glimmer.c -lm
}

do_install() {
    install -Dm 0755 glimmer ${D}${bindir}/glimmer
    # A hint at login, only where there is a display to play on.
    install -d ${D}${sysconfdir}/profile.d
    echo '[ -e /dev/fb0 ] && echo "Run glimmer to play (arrows move, Space blooms, Esc twice quits)."' \
        > ${D}${sysconfdir}/profile.d/glimmer.sh
}
