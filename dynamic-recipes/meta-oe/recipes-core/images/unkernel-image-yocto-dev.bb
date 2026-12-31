SUMMARY = "core-image-minimal that can build Yocto images itself, in the browser"
DESCRIPTION = "The tools that OE-Core asks for, all in WebAssembly, and yocto-build, which builds \
core-image-minimal with the disk of scripts/yocto-cache.sh."
LICENSE = "MIT"

require recipes-core/images/core-image-minimal.bb

IMAGE_INSTALL += "yocto-dev"
COMPATIBLE_MACHINE = "unkernel-wasm32"
