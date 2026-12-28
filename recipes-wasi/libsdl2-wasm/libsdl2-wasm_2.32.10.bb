# The same source as oe-core's libsdl2, for wasm32 programs (wasm-cmake.bbclass).
FILESEXTRAPATHS:prepend := "${THISDIR}/files:${COREBASE}/meta/recipes-graphics/libsdl2/libsdl2:"
require recipes-graphics/libsdl2/libsdl2_${PV}.bb

SUMMARY = "SDL2 for wasm32 programs in an unkernel guest"
DESCRIPTION = "A static library whose video driver 'evdev' shows its window on \
/dev/fb0 and reads the keyboard and mouse from /dev/input. No sound, no GL."
PROVIDES = "${PN}"
DEPENDS = ""
BBCLASSEXTEND = ""

SRC_URI += "file://0001-dummy-show-the-evdev-driver-s-picture-on-dev-fb0.patch"

inherit wasm-cmake nopackages

PACKAGECONFIG = ""
# The class that disables sdl2-config looks for it in ${bindir}.
BINCONFIG = ""
EXTRA_OECMAKE = "-DCMAKE_INSTALL_PREFIX=${libdir}/musl-wasm \
                 -DCMAKE_INSTALL_LIBDIR=lib -DCMAKE_INSTALL_INCLUDEDIR=include \
                 -DSDL_SHARED=OFF -DSDL_STATIC=ON -DSDL_TEST=OFF -DSDL_RPATH=OFF \
                 -DSDL_X11=OFF -DSDL_WAYLAND=OFF -DSDL_KMSDRM=OFF -DSDL_OPENGL=OFF \
                 -DSDL_OPENGLES=OFF -DSDL_VULKAN=OFF -DSDL_ALSA=OFF -DSDL_OSS=OFF \
                 -DSDL_PULSEAUDIO=OFF -DSDL_PIPEWIRE=OFF -DSDL_LIBUDEV=OFF -DSDL_DBUS=OFF \
                 -DSDL_IBUS=OFF -DSDL_HIDAPI=OFF -DSDL_DUMMYVIDEO=ON -DSDL_DUMMYAUDIO=ON \
                 -DSDL_DISKAUDIO=OFF"
