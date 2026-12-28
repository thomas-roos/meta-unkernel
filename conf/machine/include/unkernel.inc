# What the machines for unkernel share: all but the architecture of user space.

# ponytail: no kernel here; unkernel.wasm brings its own (no modules either).
PREFERRED_PROVIDER_virtual/kernel = "linux-dummy"
MACHINE_FEATURES = ""

# The console is hvc0 and kwbox owns it (kw-distro: inittab or systemd unit):
# no getty, no VT.
SERIAL_CONSOLES = ""
USE_VT = "0"

# The glue every image needs: kw-distro's boot glue for the kw layer, sudo.
MACHINE_ESSENTIAL_EXTRA_RDEPENDS += "kw-distro"
IMAGE_CLASSES += "unkernel-image"

# unkernel boots an ext4 or erofs file system labelled kwroot. erofs with
# zstd is what upstream ships: a third of the size, read-only (unkernel puts
# an overlay on top anyway), streams well over HTTP. lz4 does not work on
# this kernel (VMALLOC_FLAT). ext4 too, for tools that want to open it.
IMAGE_FSTYPES = "erofs ext4"
EXTRA_IMAGECMD:erofs = "-zzstd,level=15 -C131072 -L kwroot"
EXTRA_IMAGECMD:ext4 = "-i 4096 -L kwroot"

# No hardware, so no hardware database (about 20 MB).
BAD_RECOMMENDATIONS += "udev-hwdb"

# A web page that boots the image in a browser: ${DEPLOY_DIR_IMAGE}/unkernel-web.
EXTRA_IMAGEDEPENDS += "unkernel-web:do_deploy"
