SUMMARY = "Python in WebAssembly as an archive, for images whose user space is aarch64"
DESCRIPTION = "unkernel-image-yocto-dev runs BitBake with it (recipe yocto-dev-python)."
LICENSE = "MIT"

inherit image

PACKAGE_INSTALL = "python3-modules python3-websockets"
IMAGE_FSTYPES = "tar.zst"
IMAGE_LINGUAS = ""
EXTRA_IMAGEDEPENDS = ""
# Nobody boots or logs in to it.
IMAGE_FEATURES = ""

COMPATIBLE_MACHINE = "unkernel-wasm32"
