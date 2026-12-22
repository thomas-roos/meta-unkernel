FILESEXTRAPATHS:prepend:unkernel-tiny := "${THISDIR}/${BPN}:"

# Static: the image needs no C library or dynamic loader of its own.
SRC_URI:append:unkernel-tiny = " file://tiny.cfg"
