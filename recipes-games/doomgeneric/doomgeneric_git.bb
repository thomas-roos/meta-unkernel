SUMMARY = "Doom, as doomgeneric, on the Linux framebuffer and evdev"
DESCRIPTION = "id Software's Doom engine (GPL) through doomgeneric's Linux \
backend: draws on /dev/fb0 and reads the keyboard from evdev, no X or SDL. \
Needs an IWAD: freedoom (free game data) is the default."
HOMEPAGE = "https://github.com/ozkl/doomgeneric"
LICENSE = "GPL-2.0-or-later"
LIC_FILES_CHKSUM = "file://LICENSE;md5=b234ee4d69f5fce4486a80fdaf4a4263"

SRC_URI = "git://github.com/ozkl/doomgeneric;protocol=https;branch=master \
           file://0001-linuxvt-run-without-dev-tty0.patch \
           file://doom"
SRCREV = "e257a09527062bfb986b6e5e0780839b6cbd5b71"
PV = "0.0+git"

RRECOMMENDS:${PN} = "freedoom"

# Objects and the binary outside the source tree (its doomgeneric/ is a directory).
B = "${WORKDIR}/build"
do_compile[cleandirs] = "${B}"

do_compile() {
    # The Makefile's object list, with the Linux framebuffer/evdev backend
    # instead of the X11 one. CFLAGS from the environment: the Makefile adds
    # its defines to them.
    objs=$(sed -n 's/^SRC_DOOM = //p' ${S}/doomgeneric/Makefile | sed 's/doomgeneric_xlib\.o/doomgeneric_linuxvt.o/')
    CFLAGS="${CFLAGS}" LDFLAGS="${LDFLAGS}" oe_runmake -C ${S}/doomgeneric \
        CC="${CC}" LIBS="-lm" SRC_DOOM="$objs" OBJDIR=${B}/obj OUTPUT=${B}/doomgeneric
}

do_install() {
    install -Dm 0755 ${B}/doomgeneric ${D}${bindir}/doomgeneric
    install -m 0755 ${UNPACKDIR}/doom ${D}${bindir}/doom
    install -d ${D}${sysconfdir}/profile.d
    echo '[ -e /dev/fb0 ] && echo "Run doom to play Freedoom (arrows move, Ctrl fires, Space opens, Esc for the menu)."' \
        > ${D}${sysconfdir}/profile.d/doom.sh
}
