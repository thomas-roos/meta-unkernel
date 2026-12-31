SUMMARY = "core-image-minimal and Hello World: the image to build in the guest"
LICENSE = "MIT"

require recipes-core/images/core-image-minimal.bb

IMAGE_INSTALL += "hello"
