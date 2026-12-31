# WebAssembly: without a PACKAGECONFIG the video driver "evdev" shows the window on
# /dev/fb0, drawn in software, and reads keyboard and mouse from /dev/input. "kmsdrm" is
# for GL, see the fragment gzdoom-wasm.
FILESEXTRAPATHS:prepend:wasm32 := "${THISDIR}/files:"
SRC_URI:append:wasm32 = " file://0001-dummy-show-the-evdev-driver-s-picture-on-dev-fb0.patch"

PACKAGECONFIG:wasm32 ?= ""
# What would be loaded at run time, and there is no dynamic linker.
EXTRA_OECMAKE:append:wasm32 = " -DSDL_SHARED=OFF -DSDL_STATIC=ON -DSDL_TEST=OFF \
                                -DSDL_DUMMYVIDEO=ON -DSDL_HIDAPI=OFF -DSDL_LIBUDEV=OFF \
                                -DSDL_DBUS=OFF -DSDL_IBUS=OFF -DSDL_KMSDRM_SHARED=OFF"
